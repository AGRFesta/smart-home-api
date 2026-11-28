package org.agrfesta.sh.api.core.application.usecases.devices

import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DeviceViewRepository
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.alerts.AlertTarget
import org.agrfesta.sh.api.core.domain.alerts.AlertType
import org.agrfesta.sh.api.domain.aDeviceView
import org.agrfesta.sh.api.domain.anAlert
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.sh.api.utils.FakeDeviceBatteryRepository
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class GetDeviceServiceTest {
    private val deviceViewRepository: DeviceViewRepository = mockk()
    private val deviceBatteryRepository = FakeDeviceBatteryRepository()
    private val alertsRepository = FakeAlertsRepository()

    private val sut = GetDeviceService(deviceViewRepository, deviceBatteryRepository, alertsRepository)

    @Test
    fun `execute() returns the device view the repository returns`() {
        // Given
        val deviceId = UUID.randomUUID()
        val view = aDeviceView(uuid = deviceId)
        every { deviceViewRepository.findById(deviceId) } returns view.right()

        // When
        val result = sut.execute(deviceId).shouldBeRight()

        // Then
        result shouldBe view.copy(activeAlerts = emptySet())
        verify { deviceViewRepository.findById(deviceId) }
    }

    @Test
    fun `execute() enriches the view with the cached battery level`() {
        // Given
        val deviceId = UUID.randomUUID()
        val view = aDeviceView(uuid = deviceId, batteryLevel = null)
        every { deviceViewRepository.findById(deviceId) } returns view.right()
        deviceBatteryRepository.givenBatteryLevel(view, 64)

        // When
        val result = sut.execute(deviceId).shouldBeRight()

        // Then
        withClue("view should carry the cached battery level returned by deviceBatteryRepository") {
            result.batteryLevel shouldBe 64
        }
    }

    @Test
    fun `execute() enriches the view with the types of the open alerts targeting the device`() {
        // Given
        val deviceId = UUID.randomUUID()
        val view = aDeviceView(uuid = deviceId)
        every { deviceViewRepository.findById(deviceId) } returns view.right()
        alertsRepository.givenAlert(anAlert(type = AlertType.BATTERY_LOW, target = AlertTarget.Device(deviceId)))

        // When
        val result = sut.execute(deviceId).shouldBeRight()

        // Then
        withClue("activeAlerts") {
            result.activeAlerts shouldBe setOf(AlertType.BATTERY_LOW)
        }
    }

    @Test
    fun `execute() activeAlerts is empty when the open alerts do not target the device`() {
        // Given
        val deviceId = UUID.randomUUID()
        val view = aDeviceView(uuid = deviceId)
        every { deviceViewRepository.findById(deviceId) } returns view.right()
        alertsRepository.givenAlert(
            anAlert(target = AlertTarget.Device(UUID.randomUUID())),
            anAlert(target = AlertTarget.Global),
            anAlert(target = AlertTarget.Device(deviceId), lifecycle = AlertLifecycle.Resolved(Instant.now()))
        )

        // When
        val result = sut.execute(deviceId).shouldBeRight()

        // Then
        withClue("activeAlerts should ignore the open alerts of other targets and the resolved alerts") {
            result.activeAlerts shouldBe emptySet<AlertType>()
        }
    }

    @Test
    fun `execute() activeAlerts is null when the open alerts lookup fails`() {
        // Given
        val deviceId = UUID.randomUUID()
        val view = aDeviceView(uuid = deviceId)
        every { deviceViewRepository.findById(deviceId) } returns view.right()
        alertsRepository.givenReadFails()

        // When
        val result = sut.execute(deviceId).shouldBeRight()

        // Then
        withClue("activeAlerts") {
            result.activeAlerts shouldBe null
        }
    }
}
