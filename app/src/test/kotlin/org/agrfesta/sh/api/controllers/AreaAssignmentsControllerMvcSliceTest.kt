package org.agrfesta.sh.api.controllers

import arrow.core.left
import arrow.core.right
import com.ninjasquad.springmockk.MockkBean
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.AssignActuatorToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.AssignSensorToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.UnassignActuatorFromAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.UnassignSensorFromAreaUseCase
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.ACTUATOR
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.SENSOR
import org.agrfesta.sh.api.core.domain.failures.ActuatorNotAssigned
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.NotASensor
import org.agrfesta.sh.api.core.domain.failures.NotAnActuator
import org.agrfesta.sh.api.core.domain.failures.SameAreaAssignment
import org.agrfesta.sh.api.core.domain.failures.SensorAlreadyAssigned
import org.agrfesta.sh.api.core.domain.failures.SensorNotAssigned
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.security.SecurityConfig
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestConstructor
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.util.UUID

@WebMvcTest(AreaAssignmentsController::class)
@Import(SecurityConfig::class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@ActiveProfiles("test")
class AreaAssignmentsControllerMvcSliceTest(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    @MockkBean private val assignSensorToAreaUseCase: AssignSensorToAreaUseCase,
    @MockkBean private val assignActuatorToAreaUseCase: AssignActuatorToAreaUseCase,
    @MockkBean private val unassignSensorFromAreaUseCase: UnassignSensorFromAreaUseCase,
    @MockkBean private val unassignActuatorFromAreaUseCase: UnassignActuatorFromAreaUseCase
) {
    private val authTestSupport = AuthTestSupport(mockMvc, objectMapper)

    // /// assignSensorToArea //////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `assignSensorToArea() auth tests`() = authTestSupport.dynamicTestsBy {
        put("/areas/${UUID.randomUUID()}/sensors/${UUID.randomUUID()}")
    }

    @Test fun `assignSensorToArea() returns 404 when device is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignSensorToAreaUseCase.execute(areaId, deviceId) } returns DeviceNotFound(deviceId).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '$deviceId' is missing!"
    }

    @Test fun `assignSensorToArea() returns 204 when sensor is already assigned to the same area`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignSensorToAreaUseCase.execute(areaId, deviceId) } returns SameAreaAssignment.left()

        mockMvc.perform(
            put("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    @Test fun `assignSensorToArea() returns 400 when sensor is already assigned to another area`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignSensorToAreaUseCase.execute(areaId, deviceId) } returns SensorAlreadyAssigned.left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isBadRequest)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '$deviceId' is already assigned to another area!"
    }

    @Test fun `assignSensorToArea() returns 400 when device is not a sensor`() {
        val areaId = UUID.randomUUID()
        val device = anActuator()
        every { assignSensorToAreaUseCase.execute(areaId, device.uuid) } returns
            NotASensor(device.uuid, roles = setOf(ACTUATOR)).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/sensors/${device.uuid}").authenticated()
        )
            .andExpect(status().isBadRequest)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '${device.uuid}' is not a sensor!"
    }

    @Test fun `assignSensorToArea() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignSensorToAreaUseCase.execute(areaId, deviceId) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `assignSensorToArea() returns 500 on AssignmentRepositoryError`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignSensorToAreaUseCase.execute(areaId, deviceId) } returns AssignmentRepositoryError.left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Unable to assign sensor '$deviceId' to area '$areaId'!"
    }

    @Test fun `assignSensorToArea() returns 204 on success`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignSensorToAreaUseCase.execute(areaId, deviceId) } returns Unit.right()

        mockMvc.perform(
            put("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    // /// assignActuatorToArea ////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `assignActuatorToArea() auth tests`() = authTestSupport.dynamicTestsBy {
        put("/areas/${UUID.randomUUID()}/actuators/${UUID.randomUUID()}")
    }

    @Test fun `assignActuatorToArea() returns 400 when device is not an actuator`() {
        val areaId = UUID.randomUUID()
        val device = aSensor()
        every { assignActuatorToAreaUseCase.execute(areaId, device.uuid) } returns
            NotAnActuator(device.uuid, roles = setOf(SENSOR)).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/actuators/${device.uuid}").authenticated()
        )
            .andExpect(status().isBadRequest)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '${device.uuid}' is not an actuator!"
    }

    @Test fun `assignActuatorToArea() returns 404 when device is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignActuatorToAreaUseCase.execute(areaId, deviceId) } returns DeviceNotFound(deviceId).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '$deviceId' is missing!"
    }

    @Test fun `assignActuatorToArea() returns 204 when actuator is already assigned to the same area`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignActuatorToAreaUseCase.execute(areaId, deviceId) } returns SameAreaAssignment.left()

        mockMvc.perform(
            put("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    @Test fun `assignActuatorToArea() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignActuatorToAreaUseCase.execute(areaId, deviceId) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `assignActuatorToArea() returns 500 on AssignmentRepositoryError`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignActuatorToAreaUseCase.execute(areaId, deviceId) } returns AssignmentRepositoryError.left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Unable to assign actuator '$deviceId' to area '$areaId'!"
    }

    @Test fun `assignActuatorToArea() returns 204 on success`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { assignActuatorToAreaUseCase.execute(areaId, deviceId) } returns Unit.right()

        mockMvc.perform(
            put("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    // /// unassignSensorFromArea //////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `unassignSensorFromArea() auth tests`() = authTestSupport.dynamicTestsBy {
        delete("/areas/${UUID.randomUUID()}/sensors/${UUID.randomUUID()}")
    }

    @Test fun `unassignSensorFromArea() returns 500 on AssignmentRepositoryError`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignSensorFromAreaUseCase.execute(areaId, deviceId) } returns AssignmentRepositoryError.left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Unable to unassign sensor '$deviceId' from area '$areaId'!"
    }

    @Test fun `unassignSensorFromArea() returns 204 on success`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignSensorFromAreaUseCase.execute(areaId, deviceId) } returns Unit.right()

        mockMvc.perform(
            delete("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    @Test fun `unassignSensorFromArea() returns 404 when sensor is not assigned to this area`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignSensorFromAreaUseCase.execute(areaId, deviceId) } returns SensorNotAssigned.left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Sensor with id '$deviceId' is not assigned to area '$areaId'!"
    }

    @Test fun `unassignSensorFromArea() returns 404 when device is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignSensorFromAreaUseCase.execute(areaId, deviceId) } returns DeviceNotFound(deviceId).left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '$deviceId' is missing!"
    }

    @Test fun `unassignSensorFromArea() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignSensorFromAreaUseCase.execute(areaId, deviceId) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/sensors/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    // /// unassignActuatorFromArea ////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `unassignActuatorFromArea() auth tests`() = authTestSupport.dynamicTestsBy {
        delete("/areas/${UUID.randomUUID()}/actuators/${UUID.randomUUID()}")
    }

    @Test fun `unassignActuatorFromArea() returns 500 on AssignmentRepositoryError`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignActuatorFromAreaUseCase.execute(areaId, deviceId) } returns AssignmentRepositoryError.left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Unable to unassign actuator '$deviceId' from area '$areaId'!"
    }

    @Test fun `unassignActuatorFromArea() returns 204 on success`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignActuatorFromAreaUseCase.execute(areaId, deviceId) } returns Unit.right()

        mockMvc.perform(
            delete("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    @Test fun `unassignActuatorFromArea() returns 404 when actuator is not assigned to this area`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignActuatorFromAreaUseCase.execute(areaId, deviceId) } returns ActuatorNotAssigned.left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Actuator with id '$deviceId' is not assigned to area '$areaId'!"
    }

    @Test fun `unassignActuatorFromArea() returns 404 when device is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignActuatorFromAreaUseCase.execute(areaId, deviceId) } returns DeviceNotFound(deviceId).left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Device with id '$deviceId' is missing!"
    }

    @Test fun `unassignActuatorFromArea() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        every { unassignActuatorFromAreaUseCase.execute(areaId, deviceId) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/actuators/$deviceId").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////
}
