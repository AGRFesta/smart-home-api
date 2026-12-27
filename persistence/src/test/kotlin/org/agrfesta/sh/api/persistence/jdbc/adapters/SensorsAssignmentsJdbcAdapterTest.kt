package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.SensorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.domain.aSensorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.SensorsAssignmentsRepositoryContract
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.*

class SensorsAssignmentsJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: SensorsAssignmentsJdbcAdapter
    @Autowired private lateinit var areasAdapter: AreasJdbcAdapter
    @Autowired private lateinit var devicesAdapter: DevicesJdbcAdapter

    @Nested
    inner class Contract : SensorsAssignmentsRepositoryContract() {
        override val sut: SensorsAssignmentsRepository get() = this@SensorsAssignmentsJdbcAdapterTest.sut
        override val areas: AreasRepository get() = areasAdapter
        override val devices: DevicesRepository get() = devicesAdapter

        @BeforeEach
        fun stubCreationAndConnectionInstant() {
            every { timeProvider.now() } returns Instant.now()
        }
    }

    @Test
    fun `assign() Stores an active row with connectedOn from the time provider`() {
        val connectedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
        every { timeProvider.now() } returns connectedAt
        val area = anArea().also { areasRepo.persist(it) }
        val sensorId = UUID.randomUUID()
        devicesRepo.persist(sensorId, aSensorProviderData())

        sut.assign(area.uuid, sensorId).shouldBeRight()

        sensorsAssignmentsRepo.findByDevice(sensorId).shouldHaveSize(1).first().also {
            withClue("the stored row should reference the area") { it.areaUuid shouldBe area.uuid }
            withClue("the stored row should reference the sensor") { it.sensorUuid shouldBe sensorId }
            withClue("connectedOn should be the instant of the time provider") { it.connectedOn shouldBe connectedAt }
            withClue("disconnectedOn should be null on an active row") { it.disconnectedOn.shouldBeNull() }
        }
    }

    @Test
    fun `unassign() Sets disconnectedOn from the time provider and keeps the row`() {
        val connectedAt = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.MICROS)
        val disconnectedAt = connectedAt.plusSeconds(1800)
        every { timeProvider.now() } returns connectedAt
        val area = anArea().also { areasRepo.persist(it) }
        val sensorId = UUID.randomUUID()
        devicesRepo.persist(sensorId, aSensorProviderData())
        sensorsAssignmentsRepo.persistAssignment(areaId = area.uuid, deviceId = sensorId)
        every { timeProvider.now() } returns disconnectedAt

        sut.unassign(area.uuid, sensorId).shouldBeRight()

        sensorsAssignmentsRepo.findByDevice(sensorId).shouldHaveSize(1).first().also {
            withClue("connectedOn should stay the instant of the assignment") { it.connectedOn shouldBe connectedAt }
            withClue("disconnectedOn should be the instant of the time provider") {
                it.disconnectedOn shouldBe disconnectedAt
            }
        }
    }

    @Test
    fun `assign() Returns AssignmentRepositoryError when findByDevice throws a DataAccessException`() {
        val areaId = UUID.randomUUID()
        val sensorId = UUID.randomUUID()
        every { sensorsAssignmentsRepo.findByDevice(sensorId) } throws object : DataAccessException("DB failure") {}

        sut.assign(areaId, sensorId)
            .shouldBeLeft()
            .shouldBe(AssignmentRepositoryError)
    }

    @Test
    fun `unassign() Returns AssignmentRepositoryError when a DataAccessException is thrown`() {
        val areaId = UUID.randomUUID()
        val sensorId = UUID.randomUUID()
        every {
            sensorsAssignmentsRepo.disconnectSensor(areaId, sensorId)
        } throws object : DataAccessException("DB failure") {}

        sut.unassign(areaId, sensorId)
            .shouldBeLeft()
            .shouldBe(AssignmentRepositoryError)
    }
}
