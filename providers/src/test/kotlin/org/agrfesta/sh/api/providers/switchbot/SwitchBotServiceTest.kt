package org.agrfesta.sh.api.providers.switchbot

import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.junit.jupiter.api.Test

class SwitchBotServiceTest {
    private val devicesClient: SwitchBotDevicesClient = mockk()
    private val mapper = jacksonObjectMapper()

    private val sut = SwitchBotService(devicesClient)

    @Test
    fun `getAllDevices() maps the device model from its type`() {
        // Given
        val meterDevice = mapper.aSwitchBotDevice(deviceType = SwitchBotDeviceType.METER)
        coEvery { devicesClient.getDevices() } returns
            mapper.aSwitchBotDevicesListSuccessResponse(listOf(meterDevice))

        // When
        val result = sut.getAllDevices().shouldBeRight()

        // Then
        val device = result.single()
        withClue("model should be derived from the SwitchBot device type") {
            device.model shouldBe DeviceModel("switchbot/Meter")
        }
    }

    @Test
    fun `getAllDevices() ignores a device field that SwitchBotDevice does not declare`() {
        // Given
        val device = (mapper.aSwitchBotDevice(deviceId = "F4E269B8A0E0") as ObjectNode)
            .put("master", true)
        coEvery { devicesClient.getDevices() } returns
            mapper.aSwitchBotDevicesListSuccessResponse(listOf(device))

        // When
        val result = sut.getAllDevices()

        // Then
        withClue("a device with an undeclared field should still be returned") {
            result.shouldBeRight().single().deviceProviderId shouldBe "F4E269B8A0E0"
        }
    }
}
