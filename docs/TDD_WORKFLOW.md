# TDD Methodology (Test-Driven Development)

This project strictly follows TDD. You are not allowed to write tests and implementation at the same time. You must follow the incremental cycle (Phase 0 to Phase 3).

**GOLDEN RULE:** The only human gate is the **Phase 0 test list**. Once the list is approved, you run the RED → GREEN → REFACTOR loop **autonomously**: you execute the tests yourself, you judge every cycle against its **pre-declared expectation** (see Execution Harness), and you stop early only when an escalation condition is met. Never proceed past a cycle whose observed outcome does not match its pre-declared expectation.

## Test Writing Guidelines & Conventions
When generating or modifying tests, you must adhere to the following rules:
* **Behavior over Implementation:** Test the actual behavior and output of the component, not its internal implementation details.
* **Mocking Boundaries:** Use mocks and stubs ONLY for system boundaries (e.g., API calls, external services, databases, filesystem). **Never** mock internal logic or private methods. Rely on Dependency Injection.
* **State over interactions (Chicago school):** At outbound ports prefer **in-memory fakes** and assert on the **resulting state**, not on calls (`verify`) against mocks. Interaction verification is legitimate **only when the interaction itself is the contract** — the wire protocol of a transport adapter (request bodies/headers/sequences observed at the HTTP boundary), or a port whose only effect is the call itself (e.g. a notification dispatcher). **Non-interaction assertions** ("method X was never called") are forbidden unless the absence of the call is an explicit domain requirement.
* **Test Organization:** Prefer one test class per method under test (e.g., `FooServiceBarMethodTest.kt`) ONLY when the methods have significantly different setup, or when the class grows beyond ~400 lines. If the shared setup dominates, keep tests together or extract a base class.
* **Visual Structure (Arrange-Act-Assert):** The body of the test MUST be visually separated into three distinct blocks (e.g., using `// Given`, `// When`, `// Then` comments or blank lines) to clearly separate data setup, execution, and verification.
* **Explicit "Given" Phase:**
    * **Subject setup — always explicit:** Declare any value, mock behavior, or state that is the **primary subject** of the test directly in the test body, even if the same value is already provided as a default by an Object Mother, `init` block, or `@BeforeEach`. The subject must be visible at a glance.
    * **Non-subject setup — centralize, don't repeat:** Setup that is shared across multiple tests and is **not the subject** of any of them must be extracted to a single point (`init` block or `@BeforeEach`). Repeating it in every test body is noise that obscures what each test is actually about.

> ❗ **Given phase checklist — apply at every Phase 3 (Refactor):**
> 1. Does any `@BeforeEach` / `init` block contain setup that IS the subject of at least one test? → move it into that test body.
> 2. Does any test body repeat setup that is shared and NOT the subject of any test? → extract it to `@BeforeEach` / `init`.
> 3. Is the SUT construction repeated in every test? → move it to a field, unless constructor args vary per test.
> 4. Could a reader understand *what* this test is about from the Given block alone, without reading the rest of the class? → if not, something is in the wrong place.
* **Descriptive Naming:** Test names must clearly state the behavior being verified and the context (e.g., in Kotest use clear string descriptions like `"should return error when input is negative"`).
* **Assertions & Arrow `Either`:** * For collections or complex objects, wrap assertions with `withClue("context message") { ... }` instead of relying solely on `shouldBe` diff output.
    * When asserting on Arrow `Either` results, **never** just check if it is left or right. You must assert the exact type of the domain error using strongly typed assertions (e.g., `result.shouldBeLeft().shouldBeInstanceOf<AreaCreationFailure.NameAlreadyExists>()`).
    * ❗️ **On an `Either` whose `Right` is nullable, `shouldBeRight()` hands back a nullable** — the repository lookups that return `null` for "not found" (`PropertyRepository.findEntry`, `TemperatureSettingsRepository.findAreaSetting`) are all of this shape. Reaching through it with `?.` and comparing against `null` is **vacuous**: `result.shouldBeRight()?.expiresAt shouldBe null` is satisfied by a `Right(null)`, i.e. by the row not being found at all, which is the opposite of what such a test means. Assert the **whole value** instead — `result.shouldBeRight() shouldBe PropertyEntry(...)` — which no miss can satisfy. The trap needs all three of nullable `Right`, `?.`, and an expected `null`: with a non-null expectation the safe call is harmless, which is why it is invisible when you write it and why the test stays green with the right name on it.

---

## Test Infrastructure

### Test Levels
The project has three distinct test layers. Use the right one for the right scope:

| Level | Annotation / Base class | Scope | When to use |
|---|---|---|---|
| **Unit** | plain JUnit 6 + in-memory fakes of the outbound ports | Single class in isolation | Domain logic, value objects, pure functions |
| **MVC Slice** | `@WebMvcTest` + `@Import(SecurityConfig::class)` | Controller + Spring Security only | HTTP mapping, request validation, auth, error responses |
| **Persistence Slice** | extends `AbstractDaoJdbcImplTest` (`@JdbcTest`) | JDBC layer + real Postgres via Testcontainers | Outbound adapter (DAO) behaviour, SQL queries, error mapping |
| **Integration** | extends `AbstractIntegrationTest` | Full Spring context + real Postgres + real Redis | Verify wiring between all components. One test per flow covering the happy path. |

### Test Frameworks & Tools
- **Assertions:** [Kotest](https://kotest.io/) — `shouldBe`, `withClue { }`, `shouldBeRight`, `shouldBeLeft`.
- **Test doubles in unit tests:** an in-memory fake in `core/src/testFixtures` replaces an outbound
  port, as the rule "State over interactions" above prescribes. [MockK](https://mockk.io/) replaces
  a collaborator only where that rule admits interaction verification, and stubs a read-only port
  with one method, such as `TimeProvider` or `RandomGenerator`.
- **Test doubles in slice and integration tests:** [SpringMockK](https://github.com/Ninja-Squad/springmockk) (`@MockkBean`, `@MockkSpyBean`).
- **HTTP testing (integration):** [RestAssured](https://rest-assured.io/).
- **HTTP testing (slice):** Spring `MockMvc`.
- **Infrastructure:** [Testcontainers](https://testcontainers.com/).
- **Property-based testing:** [Kotest Property](https://kotest.io/docs/proptest/property-based-testing.html) — `checkAll`, `Arb`. Annotate the class/method with `@PropertyBasedTest`, use the shared `pbtConfig` (fixed seed, reproducible) and the domain `Arb`s in `core` test fixtures (`Arb.percentage()`, `Arb.temperature()`).

### Contract tests of a fake

A fake replaces an adapter in the unit tests of the core. A contract test checks that the fake
returns the same outcomes as the adapter. It is an abstract test class that describes the outcomes of
one port through the methods of that port only, and two subclasses run it: one on the fake, one on
the adapter. When a case passes on one side and fails on the other, the build fails.

- **Where it lives:** the abstract class `<Port>Contract` sits in `core/src/testFixtures`, next to the
  fake. Its subclasses build the implementation under test.
- **How it runs on the fake:** a class `Fake<Port>ContractTest` in `core/src/test` extends the
  contract and builds a new fake.
- **How it runs on the adapter:** an inner class `@Nested inner class Contract` inside the adapter test
  extends the contract and returns the adapter. The inner class inherits the Spring context of the
  outer class. ❗️ The contract is an abstract class, never a JUnit interface with default `@Test`
  methods: without `-Xjvm-default=all`, JUnit does not see the Kotlin default methods, the contract
  runs zero tests, and the build stays green.
- **The state is prepared through the port only**, never with a `given…` method of the fake nor with
  the JDBC repository inside the adapter: the same case must run on both sides.
- **A row that a foreign key requires is prepared through the port that owns it.** The contract
  declares an abstract property for each other port it needs, for example `areas: AreasRepository`,
  and creates the row through that port. The adapter test returns the JDBC adapter of the Spring
  context; the fake test returns the fake of that port. The fake under test receives the same port in
  its constructor, and returns the outcome of the foreign key violation when the row is missing. In
  the unit tests of the core, the fake under test and the service receive the same instance of the
  other fake.
- **A port with no method that writes is prepared through the port that writes in production.** The
  contract declares that port as an abstract property, for example
  `dispatcher: NotificationDispatcher`, and writes the rows through it. The fake under test implements
  both ports, because in production they write and read the same table.
- **An input from the environment is controlled through an abstract method of the contract.** Such an
  input is a value that the adapter reads from another port, like the current instant from
  `TimeProvider`. The contract declares an abstract method, for example `givenNow(instant)`, and each
  subclass implements it on its side: the adapter test stubs the `@MockkBean` that
  `AbstractJdbcAdapterTest` declares, the fake test changes
  the dependency that the fake receives in its constructor. The fake receives the same port that the
  adapter reads, and has no `given…` method for the environment.
- **The contract covers the domain outcomes:** found, missing, conflict, round trip. The infrastructure
  failures stay out of it, because each side simulates them differently: the fake with
  `given…Fails()`, the adapter with a `@MockkSpyBean` that throws a `DataAccessException`. They are tested
  in the adapter test and in the tests of the fake.
- **A case is written once.** An adapter test that verifies a domain outcome moves to the contract; it
  is not copied.
- **A new case of the contract runs on the adapter first.** When the adapter does not satisfy it, the
  case reveals a production bug, which becomes its own `bug` issue.
- **The fake covers only the cases that the tests use.** A later test extends it when it needs more.

A contract test does not see an error that the adapter makes symmetrically, such as a field written
to and read from the wrong column. Only an adapter test that reads the row with SQL sees it.

### Property-Based Tests (PBT): when and how

PBTs **complement, never replace** the example/table-based tests. The `pbt` tag is **excluded from pitest mutation analysis** (`excludedGroups = listOf("pbt")`), so the example tests remain the mutation oracle — every behaviour must still be pinned by at least one example test.

**When to add one.** Reach for a PBT only when all of these hold; otherwise an example test is enough:
- The subject is a **pure function, value object, or domain invariant** (no I/O, deterministic).
- The **input space is large** and example tests cannot exhaustively cover the boundaries (e.g. rounding/precision, ordering, ranges, round-trips).
- You can state an **invariant or contract** over that space — not just a single expected output.

**How it fits the cycle.** Two legitimate roles:
1. **RED-driving** — the property *is* the next behavioural increment: write it first, watch it fail (shrinking yields the minimal counterexample), then make it GREEN. Follows Phase 1→2 normally.
2. **Green-on-arrival guard** — added in **Phase 3** over the most critical logic, after an example test already drove the implementation. For a PBT guard, being GREEN the moment you write it is **expected and acceptable** — it is the documented exception to the "a test that is already GREEN is a smell" rule (that rule governs the RED-ordered example list, not guards).

**Avoid the tautology trap.** ❗️ The oracle must **not restate the production formula** — a PBT that recomputes the implementation expression co-evolves with its bugs and verifies nothing. Instead either:
- use an **independent computation** (e.g. exact integer cross-multiplication to check a `BigDecimal` comparison), or
- assert a **one-directional contract** (soundness, monotonicity, round-trip, bounds) and pin the opposite direction with an example test.

---

## Execution Harness (On-the-Loop Mode)

The user supervises **outcomes** ("on the loop"), not individual phases ("in the loop"). The user still owns: the Phase 0 gate, git (commits, branches, pushes), PRs, and issue definitions. Everything else in the loop is yours — under these mechanical, auditable rules:

### Preflight (before the first cycle)
- If the Phase 0 list includes persistence-slice or integration tests, verify Docker is running (Testcontainers requires it) **before starting**. If it is not available, STOP and report — do not start the loop and burn cycles on infrastructural failures.

### Per-cycle test execution
- Run only the test class(es) relevant to the current cycle: `./gradlew test --tests "ClassName"`.
- The full suite runs **once**, at the Definition of Done — never per cycle.
- Run every test of a cycle in this session, never through a subagent. This includes the
  persistence-slice and integration runs of a cycle. The observed output is the evidence for the
  pre-declared RED below, so only the Definition of Done is delegated.

### Pre-declared RED (the substitute for human confirmation)
- **Before** running a newly written test, state the exact expected failure: the failing test name and the failure kind — a specific assertion mismatch, or a `NotImplementedError` from a specific `TODO("...")`.
- A RED is valid **only if** the observed output matches the declaration.
  - A **compilation error is never a valid RED**.
  - A test failing for a **different reason** than declared is not a valid RED — diagnose before proceeding.
  - A test that is **GREEN on arrival** is the over-implementation smell (see Phase 2 diagnostic check): stop and resolve it, never silently cross it off.

### Audit trail
- After each cycle, report a one-line summary with the relevant evidence (observed RED reason / GREEN confirmation), so the user can audit any cycle after the fact without having gated it.

### Escalation conditions — STOP and return to the user when:
- A planned test **cannot be made RED as declared** after one diagnosis attempt (wrong-reason RED twice in a row, or GREEN on arrival that is not explained by simple over-implementation): the Phase 0 list is probably wrong — present an **amended list for re-approval**.
- A test looks **wrong as a spec** (its expectation contradicts the approved plan or the domain docs). Never bend a test to fit the implementation, and never bend the plan silently.
- A failure is **infrastructural** (Docker down, container startup, port clash, flaky environment): it is neither a RED nor a broken GREEN — report it.
- The **Definition of Done** fails in a way whose fix would require new behaviour not covered by the approved list.

---

## Phase 0: PLANNING (The Test List) — HUMAN GATE
1. Before writing any code, analyze the task and create a **strictly ordered bulleted list** of test cases you plan to write.
2. **Order by RED-ability, not by complexity.** The purpose of the ordering is that each
   test, *at the moment it is written*, can be observed failing (RED) for a genuine reason:
   it must exercise a behaviour the current production code does not yet provide, and require
   the **smallest possible new increment** of production code to turn GREEN.
   - The RED must always be an **executed test failure** — an assertion mismatch, or a
     `NotImplementedError` from a `TODO("...")` stub — **never a compilation error**. Writing
     the minimal production scaffolding needed to compile (stubs, `TODO("...")`) is part of
     arranging the RED, not a violation of it (consistent with Phase 1).
   - A test that is already GREEN the moment you write it is a smell: it either belongs
     earlier in the list, or an earlier step over-implemented (this is the same thing the
     Phase 2 *diagnostic check* catches — ordering prevents it, the check intercepts it).
   - Starting from degenerate cases (null/empty/validation) is a useful *heuristic* that
     often yields the cleanest first REDs and the smallest increments — but it is a means,
     not the rule. Where complexity ordering and RED-ability conflict, **RED-ability wins**.
   - When two behaviours are so coupled that a later test cannot be made RED in isolation,
     **say so explicitly in the plan** rather than forcing an artificial order.
3. **Batch proposals live here.** If some consecutive tests are near-identical micro-variants of the
   same increment shape (e.g. infrastructure failure → typed error mapping across the methods of one
   adapter), propose them **in the list, explicitly marked as a batch**. Batch approval happens at this
   gate — it is never inferred mid-loop.
4. **BARRIER — STOP AND ASK:** Present this list to the user and ask for approval. **Do not write any
   code** until the list is approved or amended. This is the **only** barrier in the workflow: once the
   list is approved, the RED → GREEN → REFACTOR loop below runs autonomously through the whole list,
   ending with the Definition of Done.

## Phase 1: RED (Writing ONE Single Test)
1. Pick ONLY the **first uncompleted test** from the Phase 0 list.
2. Write the code for this **SINGLE test only**. Do not write tests for the other items on the list yet, strictly following the **Test Writing Guidelines** above. Do not touch production code beyond the bare minimum required to make the test compile. If you use Kotlin's `TODO()`, **always provide a descriptive message** (e.g., `TODO("Implement validation for negative amount")`) so the test fails with a specific `NotImplementedError`, confirming the correct execution path was hit.
3. **Pre-declare the expected failure** (see Execution Harness), then run the test yourself, scoped to its class.
4. **Judge the RED yourself:** proceed to Phase 2 only if the observed failure matches the declaration.
   On a mismatch, diagnose and fix the *arrangement* of the RED (test setup, stub placement) — if it
   still mismatches, or the test is GREEN on arrival, follow the **escalation conditions**.
5. **Batch execution (micro-variants):** only for batches **approved in the Phase 0 list**. Write the
   batch, pre-declare the expected failure of **each** test, and verify them in one grouped run. A test
   that turns out GREEN or RED for the wrong reason inside the batch must be pulled out and re-run
   through the normal single-test cycle.

## Phase 2: GREEN (Minimal Implementation)
1. Write the production code to make **only that specific test pass**.
2. **Constraint:** Write *only* the simplest, minimal code necessary. Do not optimize, do not abstract, do not anticipate future test cases from your Phase 0 list.
   - Do **not** add `if/when` branches that are not exercised by the current test.
   - Do **not** propagate `Either` results through multiple cases if the current test only verifies one — use a hardcoded return or `TODO()` for untested branches.
   - **Diagnostic check:** If the *next* test on the Phase 0 list is GREEN on arrival in its own Phase 1, you over-implemented here. Stop, revert the excess, and re-introduce it only when its test demands it.
3. **Verify GREEN yourself:** run the scoped test class and confirm it passes. If it does not, iterate
   on the **implementation** — the test is the spec. If the test itself looks wrong, that is an
   escalation, not a test edit.

## Phase 3: REFACTOR & LOOP (Cleanup and Next Steps)
1. Once GREEN, analyze both the newly written production code **and** the test code. Refactor to eliminate duplication and ensure compliance with `docs/ARCHITECTURE.md`.
2. **Constraint (No Behavior Change):** During refactoring, you are **strictly forbidden** from adding new business logic, new validations, or new conditional branches. You can only restructure existing code to improve readability and remove duplication.
3. **Re-run the scoped test class(es)** touched by the refactoring and confirm they are still GREEN.
4. **LOOP:** Cross off the completed test from the Phase 0 list, report the cycle's one-line audit
   summary, announce the next test, and loop back to **Phase 1**. When the list is exhausted, run the
   **Definition of Done**.

## Definition of Done (end of flow)
This section owns what every issue completes before its code review. A session that ran the loop
above runs these steps after the last cycle. A session that did not run the loop — a structural
refactoring, a documentation or tooling change — runs them after its last change.

**Everything the issue adds to git belongs here**, because the code review reads the diff. What
happens after the review belongs to
[`.claude/skills/close-the-issue/SKILL.md`](../.claude/skills/close-the-issue/SKILL.md).

1. `./gradlew build` — full build, all modules, all tests (this is the only full-suite run of the flow).
2. `./gradlew detekt` — run it **explicitly** (do not assume `build` covers it) and leave it clean. If a
   finding can only be fixed by changing behaviour, escalate instead of fixing.
3. **Docs and changelog** — apply each checklist of [The checklists](#the-checklists) whose
   condition the change meets.
4. **The issue draft** — set the status of `issues/ISSUE-<number>-*.md` to `review`, and change
   nothing else in it. The code review reads the draft as development left it, with its test list
   and its answered questions. [`ISSUE_FORMAT.md`](ISSUE_FORMAT.md) § Sections owns the statuses.
5. **Final report to the user** — a session that ran the loop reports the completed test list with
   each cycle's outcome, any deviation from the approved plan, and the build and detekt results. Any
   other session reports what changed, which checklists applied, and the build and detekt results.
   The user takes it from here: git and the pull request are theirs. When the issue changed code,
   the report ends with the reminder of [The code review reminder](#the-code-review-reminder).

### Build and detekt through the agent

Run steps 1 and 2 through the `definition-of-done` agent (`.claude/agents/definition-of-done.md`),
not in this session. The agent keeps the Gradle output out of this session and returns the verdict:
two lines on success, the failing tests with their assertion output verbatim on failure, the failure
class when it is infrastructural. It changes no file, so every fix is made in this session. An
infrastructural failure is escalated to the user, as
[Escalation conditions](#escalation-conditions--stop-and-return-to-the-user-when) says.

### The checklists

- **A REST endpoint was added or changed.** Update `docs/api/<resource>.md`, the table in
  `docs/api/API_INDEX.md`, and the Bruno collection: `bruno/<resource>/`, one `.bru` file per
  endpoint, mirroring the existing folder structure. A request inherits the collection's bearer
  auth (`auth: inherit`); `docs/SECURITY.md` owns the API key.
- **A domain decision was added or changed.** Re-read the owning file in `docs/domain/` and update
  it so that it is still true.
- **A refactoring invariant has no test.** Run the manual check that the draft names for it, and
  report the result.
- **The changelog.** One line under `## [Unreleased]` in `CHANGELOG.md`, in the imperative mood, with
  the issue number in parentheses. Sections: `Added` (endpoints, observable behaviours), `Changed`
  (contracts, behaviours), `Fixed` (bugs with observable impact), `Security` (CVE bumps). **No**
  line for tests, internal refactoring, style cleanup or developer tooling. Example:
  `- Add \`GET /home/stream\` SSE endpoint for real-time dashboard. (#173)`

### The code review reminder

The report reminds the user to run `/code-review` on the branch in a fresh session before the
merge. **Never run it in the session that wrote the code.** That session collects and filters the
findings, and it discards the ones that contradict its own choices.

**The fresh session reads the issue draft before it reviews.** The draft is the specification the
user approved, not the reasoning of the session that wrote the code. A review without it reports
the decisions the draft already records, and it cannot find a rule that the code does not
implement.

❗️ **The diff never carries the draft.** `.gitignore` excludes `issues/`, and `/code-review` reads
the diff of the branch. A message that only names the path leaves the draft outside the review. The
message therefore asks the session to read the file and to summarise it: the summary shows that the
text is in the context before the review starts.

The reminder gives the user this message to send before `/code-review`, with the path of the draft
filled in:

```text
Read issues/ISSUE-<number>-<name>.md in full with the Read tool, then summarise its Rules,
Out of scope and Known limits in five lines. Use it this way in the review that follows:
- `Rules` and `Contract` are a checklist. Report a rule or a contract row that the diff does not
  implement or does not test.
- `Out of scope` and `Known limits` are decisions. Do not report what they already record. An
  answered question is a decision too.
- A finding that disputes a decision of the issue is allowed. Mark it as a dispute, quote the
  decision, and say why it is wrong.
```

The user sends `/code-review` after the summary. When the findings show that the review ignored the
draft, the fallback is a review without the skill: the same message, followed by a request to
review `git diff main...HEAD` against the draft. One session then reads both the draft and the diff.

### After the code review

- **A finding the user accepts is a bug fix when it changes behaviour.** It enters the loop at
  Phase 0, as any bug fix does. The Definition of Done then runs again, because its verdict covers
  the code as it stood when it ran.
- **The user declares that the review has passed.** Git and the pull request are theirs, so no
  session can observe it. Only then does
  [`.claude/skills/close-the-issue/SKILL.md`](../.claude/skills/close-the-issue/SKILL.md) apply.
