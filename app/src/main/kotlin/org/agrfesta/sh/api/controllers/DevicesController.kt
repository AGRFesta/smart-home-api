package org.agrfesta.sh.api.controllers

import arrow.core.Either
import org.agrfesta.sh.api.core.application.devices.DeviceModelCatalog
import org.agrfesta.sh.api.core.application.ports.inbounds.devices.GetDeviceUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.devices.GetDevicesUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.devices.InspectDeviceUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.devices.RefreshDevicesUseCase
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.devices.RefreshDevicesResult
import org.agrfesta.sh.api.core.domain.failures.DeviceInspectionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.DeviceRepositoryError
import org.agrfesta.sh.api.core.domain.failures.DiagnosticsNotSupported
import org.agrfesta.sh.api.core.domain.failures.DiagnosticsProviderFailure
import org.agrfesta.sh.api.core.domain.failures.RefreshDevicesError
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.ResponseEntity.internalServerError
import org.springframework.http.ResponseEntity.notFound
import org.springframework.http.ResponseEntity.ok
import org.springframework.http.ResponseEntity.status
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/devices")
class DevicesController(
    private val refreshDevicesUseCase: RefreshDevicesUseCase,
    private val getDevicesUseCase: GetDevicesUseCase,
    private val getDeviceUseCase: GetDeviceUseCase,
    private val inspectDeviceUseCase: InspectDeviceUseCase,
    private val catalog: DeviceModelCatalog
) {
    @GetMapping
    fun getDevices(
        @RequestParam(required = false) provider: Provider?,
        @RequestParam(required = false) status: DeviceStatus?,
        @RequestParam(required = false) feature: DeviceFeature?
    ): ResponseEntity<Any> =
        when (val result = getDevicesUseCase.execute(provider, status, feature)) {
            is Either.Left -> when (result.value) {
                DeviceRepositoryError -> internalServerError().body(MessageResponse("Unable to retrieve devices!"))
            }
            is Either.Right -> ok(result.value.map { it.toResponse(catalog) })
        }

    @GetMapping("/{uuid}")
    fun getById(@PathVariable uuid: UUID): ResponseEntity<Any> =
        when (val result = getDeviceUseCase.execute(uuid)) {
            is Either.Right -> ok(result.value.toResponse(catalog))
            is Either.Left -> when (result.value) {
                is DeviceNotFound -> notFound().build()
                DeviceRepositoryError -> internalServerError()
                    .body(MessageResponse("Unable to retrieve device '$uuid'!"))
            }
        }

    @GetMapping("/{uuid}/diagnostics")
    fun diagnostics(@PathVariable uuid: UUID): ResponseEntity<Any> =
        when (val result = inspectDeviceUseCase.execute(uuid)) {
            is Either.Right -> ok().contentType(MediaType.APPLICATION_JSON).body(result.value)
            is Either.Left -> when (val failure = result.value) {
                is DeviceNotFound -> notFound().build()
                DeviceInspectionStorageFailure -> internalServerError()
                    .body(MessageResponse("Unable to retrieve device '$uuid'!"))
                DiagnosticsNotSupported -> status(HttpStatus.NOT_IMPLEMENTED)
                    .body(MessageResponse("Diagnostics is not available for device '$uuid'!"))
                is DiagnosticsProviderFailure -> status(HttpStatus.BAD_GATEWAY)
                    .body(MessageResponse(failure.message ?: "Diagnostics provider failed for device '$uuid'!"))
            }
        }

    @PostMapping("/synchronizations")
    fun synchronize(): ResponseEntity<Any> =
        when (val result = refreshDevicesUseCase.execute()) {
            is Either.Left -> when (result.value) {
                RefreshDevicesError -> internalServerError().body(MessageResponse("Device synchronization failed!"))
            }
            is Either.Right -> ok(result.value.toResponse(catalog))
        }
}

data class DevicesRefreshResponse(
    val newDevices: Collection<DeviceResponse> = emptyList(),
    val updatedDevices: Collection<DeviceResponse> = emptyList(),
    val detachedDevices: Collection<DeviceResponse> = emptyList()
)

fun RefreshDevicesResult.toResponse(catalog: DeviceModelCatalog) = DevicesRefreshResponse(
    newDevices = newDevices.map { it.toResponse(catalog) },
    updatedDevices = updatedDevices.map { it.toResponse(catalog) },
    detachedDevices = detachedDevices.map { it.toResponse(catalog) }
)
