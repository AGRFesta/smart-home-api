package org.agrfesta.sh.api.controllers

import arrow.core.Either.Left
import arrow.core.Either.Right
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.AssignActuatorToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.AssignSensorToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.UnassignActuatorFromAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.areas.UnassignSensorFromAreaUseCase
import org.agrfesta.sh.api.core.domain.failures.ActuatorNotAssigned
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.NotASensor
import org.agrfesta.sh.api.core.domain.failures.NotAnActuator
import org.agrfesta.sh.api.core.domain.failures.SameAreaAssignment
import org.agrfesta.sh.api.core.domain.failures.SensorAlreadyAssigned
import org.agrfesta.sh.api.core.domain.failures.SensorNotAssigned
import org.springframework.http.HttpStatus.NOT_FOUND
import org.springframework.http.ResponseEntity
import org.springframework.http.ResponseEntity.badRequest
import org.springframework.http.ResponseEntity.internalServerError
import org.springframework.http.ResponseEntity.noContent
import org.springframework.http.ResponseEntity.status
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/areas")
class AreaAssignmentsController(
    private val assignSensorToAreaUseCase: AssignSensorToAreaUseCase,
    private val assignActuatorToAreaUseCase: AssignActuatorToAreaUseCase,
    private val unassignSensorFromAreaUseCase: UnassignSensorFromAreaUseCase,
    private val unassignActuatorFromAreaUseCase: UnassignActuatorFromAreaUseCase
) {

    @PutMapping("/{areaId}/sensors/{deviceId}")
    fun assignSensorToArea(
        @PathVariable areaId: UUID,
        @PathVariable deviceId: UUID
    ): ResponseEntity<Any> =
        when (val result = assignSensorToAreaUseCase.execute(areaId, deviceId)) {
            is Right -> noContent().build()
            is Left -> when (result.value) {
                is AreaNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Area with id '$areaId' is missing!"))
                is DeviceNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Device with id '$deviceId' is missing!"))
                is NotASensor -> badRequest()
                    .body(MessageResponse("Device with id '$deviceId' is not a sensor!"))
                SensorAlreadyAssigned -> badRequest()
                    .body(MessageResponse("Device with id '$deviceId' is already assigned to another area!"))
                SameAreaAssignment -> noContent().build()
                AssignmentRepositoryError -> internalServerError()
                    .body(MessageResponse("Unable to assign sensor '$deviceId' to area '$areaId'!"))
            }
        }

    @PutMapping("/{areaId}/actuators/{deviceId}")
    fun assignActuatorToArea(
        @PathVariable areaId: UUID,
        @PathVariable deviceId: UUID
    ): ResponseEntity<Any> =
        when (val result = assignActuatorToAreaUseCase.execute(areaId, deviceId)) {
            is Right -> noContent().build()
            is Left -> when (result.value) {
                is AreaNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Area with id '$areaId' is missing!"))
                is DeviceNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Device with id '$deviceId' is missing!"))
                is NotAnActuator -> badRequest()
                    .body(MessageResponse("Device with id '$deviceId' is not an actuator!"))
                SameAreaAssignment -> noContent().build()
                AssignmentRepositoryError -> internalServerError()
                    .body(MessageResponse("Unable to assign actuator '$deviceId' to area '$areaId'!"))
            }
        }

    @DeleteMapping("/{areaId}/actuators/{deviceId}")
    fun unassignActuatorFromArea(
        @PathVariable areaId: UUID,
        @PathVariable deviceId: UUID
    ): ResponseEntity<Any> =
        when (val result = unassignActuatorFromAreaUseCase.execute(areaId, deviceId)) {
            is Right -> noContent().build()
            is Left -> when (result.value) {
                is AreaNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Area with id '$areaId' is missing!"))
                is DeviceNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Device with id '$deviceId' is missing!"))
                ActuatorNotAssigned -> status(NOT_FOUND)
                    .body(MessageResponse("Actuator with id '$deviceId' is not assigned to area '$areaId'!"))
                AssignmentRepositoryError -> internalServerError()
                    .body(MessageResponse("Unable to unassign actuator '$deviceId' from area '$areaId'!"))
            }
        }

    @DeleteMapping("/{areaId}/sensors/{deviceId}")
    fun unassignSensorFromArea(
        @PathVariable areaId: UUID,
        @PathVariable deviceId: UUID
    ): ResponseEntity<Any> =
        when (val result = unassignSensorFromAreaUseCase.execute(areaId, deviceId)) {
            is Right -> noContent().build()
            is Left -> when (result.value) {
                is AreaNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Area with id '$areaId' is missing!"))
                is DeviceNotFound -> status(NOT_FOUND)
                    .body(MessageResponse("Device with id '$deviceId' is missing!"))
                SensorNotAssigned -> status(NOT_FOUND)
                    .body(MessageResponse("Sensor with id '$deviceId' is not assigned to area '$areaId'!"))
                AssignmentRepositoryError -> internalServerError()
                    .body(MessageResponse("Unable to unassign sensor '$deviceId' from area '$areaId'!"))
            }
        }
}
