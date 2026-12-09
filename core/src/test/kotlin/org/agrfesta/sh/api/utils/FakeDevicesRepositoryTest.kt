package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus
import org.agrfesta.sh.api.core.domain.failures.DeviceRepositoryError
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aProviderDeviceData
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The infrastructure failures of [FakeDevicesRepository], which [DevicesRepositoryContract] leaves out.
 */
class FakeDevicesRepositoryTest {
    private val sut = FakeDevicesRepository()

    // givenReadFails()

    @Test
    fun `getDeviceById() Returns DeviceRepositoryError when reads fail`() {
        val device = aDevice().also { sut.givenDevice(it) }
        sut.givenReadFails()

        sut.getDeviceById(device.uuid).shouldBeLeft() shouldBe DeviceRepositoryError
    }

    @Test
    fun `getAll() Returns DeviceRepositoryError when reads fail`() {
        sut.givenDevice(aDevice())
        sut.givenReadFails()

        sut.getAll().shouldBeLeft() shouldBe DeviceRepositoryError
    }

    @Test
    fun `getDevices() Returns DeviceRepositoryError when reads fail`() {
        sut.givenDevice(aDevice())
        sut.givenReadFails()

        sut.getDevices().shouldBeLeft() shouldBe DeviceRepositoryError
    }

    // givenCreateFails()

    @Test
    fun `create() Returns DeviceRepositoryError and stores nothing when the creation of that device fails`() {
        val data = aProviderDeviceData()
        sut.givenCreateFails(data)

        sut.create(UUID.randomUUID(), data).shouldBeLeft() shouldBe DeviceRepositoryError

        withClue("a failed create should store no device") {
            sut.storedDevices().shouldBeEmpty()
        }
    }

    @Test
    fun `create() Persists a device whose creation is not set to fail`() {
        sut.givenCreateFails(aProviderDeviceData())
        val data = aProviderDeviceData()
        val deviceId = UUID.randomUUID()

        sut.create(deviceId, data).shouldBeRight()

        withClue("only the provider data given to givenCreateFails should fail") {
            sut.storedDevices().shouldContainExactly(Device(uuid = deviceId, providerData = data))
        }
    }

    // givenUpdateFails()

    @Test
    fun `update() Returns DeviceRepositoryError and keeps the stored device when updates fail`() {
        val device = aDevice(status = DeviceStatus.PAIRED).also { sut.givenDevice(it) }
        sut.givenUpdateFails(device.uuid)

        sut.update(device.uuid, device.name, DeviceStatus.DETACHED, device.model)
            .shouldBeLeft() shouldBe DeviceRepositoryError

        withClue("a failed update should leave the stored device unchanged") {
            sut.storedDevice(device.uuid) shouldBe device
        }
    }

    @Test
    fun `update() Updates a device whose update is not set to fail`() {
        val failing = aDevice(status = DeviceStatus.PAIRED).also { sut.givenDevice(it) }
        val device = aDevice(status = DeviceStatus.PAIRED).also { sut.givenDevice(it) }
        sut.givenUpdateFails(failing.uuid)

        sut.update(device.uuid, device.name, DeviceStatus.DETACHED, device.model).shouldBeRight()

        withClue("only the devices given to givenUpdateFails should fail to update") {
            sut.storedDevice(device.uuid) shouldBe device.copy(status = DeviceStatus.DETACHED)
        }
    }
}
