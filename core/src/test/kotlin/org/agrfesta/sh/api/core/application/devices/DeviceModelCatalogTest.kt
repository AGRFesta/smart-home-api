package org.agrfesta.sh.api.core.application.devices

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.Heater
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.OnOffActuator
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.SharedHeater
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.ACTUATOR
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.SENSOR
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.junit.jupiter.api.Test

class DeviceModelCatalogTest {

    @Test fun `prototypeOf() returns the prototype registered for that model`() {
        // Given
        val model = DeviceModel("switchbot/Meter")
        val prototype = aDevicePrototype(model = model)
        val catalog = DeviceModelCatalog(listOf(prototype))

        // When
        val result = catalog.prototypeOf(model)

        // Then
        result shouldBe prototype
    }

    @Test fun `prototypeOf() returns null for an unregistered model`() {
        // Given
        val catalog = DeviceModelCatalog(listOf(aDevicePrototype(model = DeviceModel("switchbot/Meter"))))

        // When
        val result = catalog.prototypeOf(DeviceModel("switchbot/Hub Mini"))

        // Then
        result shouldBe null
    }

    @Test fun `rolesOf() returns the roles of the prototype registered for that model`() {
        // Given
        val model = DeviceModel("netatmo/Smarther")
        val catalog = DeviceModelCatalog(listOf(aDevicePrototype(model = model, roles = setOf(SENSOR, ACTUATOR))))

        // When / Then
        catalog.rolesOf(model) shouldBe setOf(SENSOR, ACTUATOR)
    }

    @Test fun `rolesOf() returns empty set for a null model`() {
        val catalog = DeviceModelCatalog(listOf(aDevicePrototype(roles = setOf(SENSOR))))

        catalog.rolesOf(null) shouldBe emptySet()
    }

    @Test fun `rolesOf() returns empty set for an unregistered model`() {
        val catalog = DeviceModelCatalog(
            listOf(aDevicePrototype(model = DeviceModel("test/known"), roles = setOf(SENSOR)))
        )

        catalog.rolesOf(DeviceModel("test/unknown")) shouldBe emptySet()
    }

    @Test fun `isHeater() returns true for a model whose driver is a Heater`() {
        // Given
        val model = DeviceModel("test/heater")
        val catalog = DeviceModelCatalog(listOf(aDevicePrototype(model = model, driverType = Heater::class)))

        // When / Then
        withClue("a model mapped to a Heater driver should be a heater") {
            catalog.isHeater(model) shouldBe true
        }
    }

    @Test fun `isHeater() returns true for a model whose driver is a SharedHeater`() {
        // Given
        val model = DeviceModel("test/shared-heater")
        val catalog = DeviceModelCatalog(listOf(aDevicePrototype(model = model, driverType = SharedHeater::class)))

        // When / Then
        withClue("a model mapped to a SharedHeater driver should be a heater, as SharedHeater implements Heater") {
            catalog.isHeater(model) shouldBe true
        }
    }

    @Test fun `isHeater() returns false for a model whose driver is an actuator that is not a Heater`() {
        // Given
        val model = DeviceModel("test/on-off")
        val catalog = DeviceModelCatalog(listOf(aDevicePrototype(model = model, driverType = OnOffActuator::class)))

        // When / Then
        withClue("a model mapped to an actuator driver that does not implement Heater should not be a heater") {
            catalog.isHeater(model) shouldBe false
        }
    }

    @Test fun `isHeater() returns false for an unregistered model`() {
        // Given
        val catalog = DeviceModelCatalog(
            listOf(aDevicePrototype(model = DeviceModel("test/heater"), driverType = Heater::class))
        )

        // When / Then
        withClue("a model unknown to the catalog should not be a heater") {
            catalog.isHeater(DeviceModel("test/unknown")) shouldBe false
        }
    }
}
