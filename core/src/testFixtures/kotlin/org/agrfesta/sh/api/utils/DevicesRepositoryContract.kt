package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.ProviderDeviceData
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus.DETACHED
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus.PAIRED
import org.agrfesta.sh.api.core.domain.devices.Provider.NETATMO
import org.agrfesta.sh.api.core.domain.devices.Provider.SWITCHBOT
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.DeviceRepositoryError
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aProviderDeviceData
import org.agrfesta.test.mothers.aProvider
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Domain outcomes of [DevicesRepository], run on every implementation of the port.
 * Every test starts from an empty repository.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class DevicesRepositoryContract {

    protected abstract val sut: DevicesRepository

    // getDeviceById()

    @Test
    fun `getDeviceById() Returns DeviceNotFound when device is missing`() {
        val missingDeviceId = UUID.randomUUID()

        sut.getDeviceById(missingDeviceId)
            .shouldBeLeft()
            .shouldBeInstanceOf<DeviceNotFound>()
            .missingDeviceId shouldBe missingDeviceId
    }

    @Test
    fun `getDeviceById() Returns device`() {
        val device = aProviderDeviceData(
            providerId = aRandomUniqueString(),
            provider = aProvider(),
            name = aRandomUniqueString()
        )
        val deviceId = UUID.randomUUID()
        sut.create(deviceId, device, DETACHED).shouldBeRight()

        sut.getDeviceById(deviceId).shouldBeRight() shouldBe aDevice(data = device, uuid = deviceId, status = DETACHED)
    }

    // getAll()

    @Test
    fun `getAll() Returns empty collection when no devices exist`() {
        sut.getAll()
            .shouldBeRight()
            .shouldHaveSize(0)
    }

    @Test
    fun `getAll() Returns all persisted devices`() {
        val paired = aDevice(data = aProviderDeviceData(), status = PAIRED)
        val detached = aDevice(data = aProviderDeviceData(), status = DETACHED)
        sut.createAll(paired, detached)

        withClue("getAll() should return every created device with its uuid and status") {
            sut.getAll().shouldBeRight().shouldContainExactlyInAnyOrder(paired, detached)
        }
    }

    // getDevices()

    @Test
    fun `getDevices() Returns all persisted devices when no filters provided`() {
        val paired = aDevice(data = aProviderDeviceData(), status = PAIRED)
        val detached = aDevice(data = aProviderDeviceData(), status = DETACHED)
        sut.createAll(paired, detached)

        withClue("getDevices() with no filter should return every created device with its uuid and status") {
            sut.getDevices().shouldBeRight().shouldContainExactlyInAnyOrder(paired, detached)
        }
    }

    @Test
    fun `getDevices() filters by provider`() {
        sut.create(UUID.randomUUID(), aProviderDeviceData(provider = SWITCHBOT)).shouldBeRight()
        sut.create(UUID.randomUUID(), aProviderDeviceData(provider = NETATMO)).shouldBeRight()

        val result = sut.getDevices(provider = SWITCHBOT).shouldBeRight()

        withClue("only SWITCHBOT devices should be returned") {
            result.map { it.provider }.shouldContainExactly(SWITCHBOT)
        }
    }

    @Test
    fun `getDevices() filters by status`() {
        sut.create(UUID.randomUUID(), aProviderDeviceData(), PAIRED).shouldBeRight()
        sut.create(UUID.randomUUID(), aProviderDeviceData(), DETACHED).shouldBeRight()

        val result = sut.getDevices(status = PAIRED).shouldBeRight()

        withClue("only PAIRED devices should be returned") {
            result.map { it.status }.shouldContainExactly(PAIRED)
        }
    }

    // create()

    @Test
    fun `create() and read back round-trips the device model`() {
        val model = DeviceModel(aRandomUniqueString())
        val device = aProviderDeviceData(model = model)
        val deviceId = UUID.randomUUID()
        sut.create(deviceId, device).shouldBeRight()

        val persisted = sut.getDeviceById(deviceId).shouldBeRight()

        withClue("the model written on create must be read back unchanged") {
            persisted.model shouldBe model
        }
    }

    @Test
    fun `create() Persists a device retrievable by the given UUID`() {
        val device = aProviderDeviceData()
        val deviceId = UUID.randomUUID()

        sut.create(deviceId, device).shouldBeRight()

        withClue("the device should be stored under the given uuid with the default PAIRED status") {
            sut.getDeviceById(deviceId).shouldBeRight() shouldBe
                aDevice(data = device, uuid = deviceId, status = PAIRED)
        }
    }

    @Test
    fun `create() Returns DeviceRepositoryError when the provider identity is already stored`() {
        val data = aProviderDeviceData()
        sut.create(UUID.randomUUID(), data).shouldBeRight()

        sut.create(UUID.randomUUID(), aProviderDeviceData(providerId = data.deviceProviderId, provider = data.provider))
            .shouldBeLeft() shouldBe DeviceRepositoryError
    }

    @Test
    fun `create() Returns DeviceRepositoryError when the uuid is already stored`() {
        val deviceId = UUID.randomUUID()
        sut.create(deviceId, aProviderDeviceData()).shouldBeRight()

        sut.create(deviceId, aProviderDeviceData())
            .shouldBeLeft() shouldBe DeviceRepositoryError
    }

    private fun DevicesRepository.createAll(vararg devices: Device) = devices.forEach {
        create(it.uuid, ProviderDeviceData(it.deviceProviderId, it.provider, it.name, it.model), it.status)
            .shouldBeRight()
    }

    // update()

    @Test
    fun `update() Updates device data`() {
        val data = aProviderDeviceData()
        val deviceId = UUID.randomUUID()
        sut.create(deviceId, data, PAIRED).shouldBeRight()
        val newName = aRandomUniqueString()

        sut.update(deviceId, newName, DETACHED, data.model).shouldBeRight()

        withClue("the stored device should carry the new name and status") {
            sut.getDeviceById(deviceId)
                .shouldBeRight().also {
                    it.name shouldBe newName
                    it.status shouldBe DETACHED
                }
        }
    }

    @Test
    fun `update() rewrites the device model`() {
        val data = aProviderDeviceData(model = DeviceModel(aRandomUniqueString()))
        val deviceId = UUID.randomUUID()
        sut.create(deviceId, data).shouldBeRight()
        val newModel = DeviceModel(aRandomUniqueString())

        sut.update(deviceId, data.name, PAIRED, newModel).shouldBeRight()

        withClue("update() must persist the refreshed model so a re-sync can repopulate it") {
            sut.getDeviceById(deviceId).shouldBeRight().model shouldBe newModel
        }
    }

    @Test
    fun `update() leaves another registered device unchanged`() {
        val dataA = aProviderDeviceData(provider = SWITCHBOT)
        val dataB = aProviderDeviceData(provider = NETATMO)
        val deviceIdA = UUID.randomUUID()
        val deviceB = aDevice(data = dataB, uuid = UUID.randomUUID(), status = PAIRED)
        sut.create(deviceIdA, dataA, PAIRED).shouldBeRight()
        sut.createAll(deviceB)
        val newName = aRandomUniqueString()

        sut.update(deviceIdA, newName, PAIRED, dataA.model).shouldBeRight()

        withClue("the updated device should carry the new name") {
            sut.getDeviceById(deviceIdA).shouldBeRight().name shouldBe newName
        }
        withClue("update() should write only the device with the given uuid, never another one") {
            sut.getDeviceById(deviceB.uuid).shouldBeRight() shouldBe deviceB
        }
    }

    @Test
    fun `update() keeps the provider identity of the device`() {
        val data = aProviderDeviceData()
        val deviceId = UUID.randomUUID()
        sut.create(deviceId, data, PAIRED).shouldBeRight()
        val newName = aRandomUniqueString()
        val newModel = DeviceModel(aRandomUniqueString())

        sut.update(deviceId, newName, DETACHED, newModel).shouldBeRight()

        withClue("update() should write name, status and model and keep provider and provider id") {
            sut.getDeviceById(deviceId).shouldBeRight() shouldBe aDevice(
                data = ProviderDeviceData(
                    deviceProviderId = data.deviceProviderId,
                    provider = data.provider,
                    name = newName,
                    model = newModel
                ),
                uuid = deviceId,
                status = DETACHED
            )
        }
    }

    @Test
    fun `update() Returns DeviceNotFound when device does not exist`() {
        val missingDeviceId = UUID.randomUUID()

        sut.update(missingDeviceId, aRandomUniqueString(), PAIRED, DeviceModel(aRandomUniqueString()))
            .shouldBeLeft()
            .shouldBeInstanceOf<DeviceNotFound>()
            .missingDeviceId shouldBe missingDeviceId
    }
}
