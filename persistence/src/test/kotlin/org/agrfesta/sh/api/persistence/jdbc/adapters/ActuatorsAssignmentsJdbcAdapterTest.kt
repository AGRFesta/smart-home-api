package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.ActuatorsAssignmentsRepositoryContract
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import java.time.Instant
import java.util.*

class ActuatorsAssignmentsJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: ActuatorsAssignmentsJdbcAdapter
    @Autowired private lateinit var areasAdapter: AreasJdbcAdapter
    @Autowired private lateinit var devicesAdapter: DevicesJdbcAdapter

    @Nested
    inner class Contract : ActuatorsAssignmentsRepositoryContract() {
        override val sut: ActuatorsAssignmentsRepository get() = this@ActuatorsAssignmentsJdbcAdapterTest.sut
        override val areas: AreasRepository get() = areasAdapter
        override val devices: DevicesRepository get() = devicesAdapter

        @BeforeEach
        fun stubCreationInstant() {
            every { timeProvider.now() } returns Instant.now()
        }
    }

    @Test
    fun `assign() Stores a row with the area and the actuator`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea().also { areasRepo.persist(it) }
        val actuatorId = UUID.randomUUID()
        devicesRepo.persist(actuatorId, anActuatorProviderData())

        sut.assign(area.uuid, actuatorId).shouldBeRight()

        actuatorsAssignmentsRepo.findByDevice(actuatorId).shouldHaveSize(1).first().also {
            withClue("the stored row should reference the area") { it.areaUuid shouldBe area.uuid }
            withClue("the stored row should reference the actuator") { it.actuatorUuid shouldBe actuatorId }
        }
    }

    @Test
    fun `unassign() Deletes the row`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea().also { areasRepo.persist(it) }
        val actuatorId = UUID.randomUUID()
        devicesRepo.persist(actuatorId, anActuatorProviderData())
        actuatorsAssignmentsRepo.persistAssignment(areaId = area.uuid, deviceId = actuatorId)

        sut.unassign(area.uuid, actuatorId).shouldBeRight()

        withClue("the row of the assignment should be deleted") {
            actuatorsAssignmentsRepo.findByDevice(actuatorId).shouldBeEmpty()
        }
    }

    @Test
    fun `assign() Returns AssignmentRepositoryError when findByDevice throws a DataAccessException`() {
        val areaId = UUID.randomUUID()
        val actuatorId = UUID.randomUUID()
        every { actuatorsAssignmentsRepo.findByDevice(actuatorId) } throws object : DataAccessException("DB failure") {}

        sut.assign(areaId, actuatorId)
            .shouldBeLeft()
            .shouldBe(AssignmentRepositoryError)
    }

    @Test
    fun `unassign() Returns AssignmentRepositoryError when a DataAccessException is thrown`() {
        val areaId = UUID.randomUUID()
        val actuatorId = UUID.randomUUID()
        every {
            actuatorsAssignmentsRepo.deleteAssignment(areaId, actuatorId)
        } throws object : DataAccessException("DB failure") {}

        sut.unassign(areaId, actuatorId)
            .shouldBeLeft()
            .shouldBe(AssignmentRepositoryError)
    }
}
