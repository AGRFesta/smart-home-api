package org.agrfesta.sh.api.core.application.usecases.devices

import arrow.core.left
import arrow.core.right
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.RandomGenerator
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesProvider
import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.devices.ProviderDeviceData
import org.agrfesta.sh.api.core.domain.failures.DevicesProviderError
import org.agrfesta.sh.api.core.domain.failures.RefreshDevicesError
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aProviderDeviceData
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

class RefreshDevicesServiceTest {
    private val devicesRepository = FakeDevicesRepository()
    private val randomGenerator: RandomGenerator = mockk()
    private val provider: DevicesProvider = mockk()

    private val sut = RefreshDevicesService(devicesRepository, setOf(provider), randomGenerator)

    @BeforeEach
    fun setUp() {
        every { provider.getAllDevices() } returns emptyList<ProviderDeviceData>().right()
        every { randomGenerator.uuid() } answers { UUID.randomUUID() }
    }

    @Test
    fun `execute() returns RefreshDevicesError when DevicesRepository getAll() fails`() {
        // Given
        devicesRepository.givenReadFails()

        // When
        val result = sut.execute()

        // Then
        result.shouldBeLeft().shouldBeInstanceOf<RefreshDevicesError>()
    }

    @Test
    fun `execute() returns empty result when no stored devices and provider returns empty list`() {
        // Given
        every { provider.getAllDevices() } returns emptyList<ProviderDeviceData>().right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        result.newDevices.shouldBeEmpty()
        result.updatedDevices.shouldBeEmpty()
        result.detachedDevices.shouldBeEmpty()
    }

    @Test
    fun `execute() returns empty result when no stored devices and provider fails`() {
        // Given
        every { provider.getAllDevices() } returns DevicesProviderError(RuntimeException("provider unavailable")).left()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        result.newDevices.shouldBeEmpty()
        result.updatedDevices.shouldBeEmpty()
        result.detachedDevices.shouldBeEmpty()
    }

    @Test
    fun `execute() returns new devices when provider returns a device not yet in the DB`() {
        // Given
        val newDeviceData = aProviderDeviceData()
        val generatedUuid = UUID.randomUUID()
        every { provider.getAllDevices() } returns listOf(newDeviceData).right()
        every { randomGenerator.uuid() } returns generatedUuid

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("newDevices should contain the persisted Device with the generated UUID") {
            result.newDevices.shouldContainExactly(Device(uuid = generatedUuid, providerData = newDeviceData))
        }
        result.updatedDevices.shouldBeEmpty()
        result.detachedDevices.shouldBeEmpty()
        withClue("the new device should be stored PAIRED under the generated UUID") {
            devicesRepository.storedDevices().shouldContainExactly(
                Device(uuid = generatedUuid, providerData = newDeviceData, status = DeviceStatus.PAIRED)
            )
        }
    }

    @Test
    fun `execute() returns updated devices when provider returns a device already persisted`() {
        // Given
        val providerDeviceData = aProviderDeviceData()
        val storedDevice = aDevice(
            providerId = providerDeviceData.deviceProviderId,
            provider = providerDeviceData.provider,
            status = DeviceStatus.PAIRED
        )
        val expectedUpdatedDevice = storedDevice.copy(
            name = providerDeviceData.name,
            status = DeviceStatus.PAIRED,
            model = providerDeviceData.model
        )
        devicesRepository.givenDevice(storedDevice)
        every { provider.getAllDevices() } returns listOf(providerDeviceData).right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        result.newDevices.shouldBeEmpty()
        withClue("updatedDevices should contain the stored device with refreshed name, PAIRED status and model") {
            result.updatedDevices.shouldContainExactly(expectedUpdatedDevice)
        }
        result.detachedDevices.shouldBeEmpty()
        withClue("the stored device should be updated with refreshed name, PAIRED status and model") {
            devicesRepository.storedDevice(storedDevice.uuid) shouldBe expectedUpdatedDevice
        }
    }

    @Test
    fun `execute() a new device carries the provider model`() {
        // Given
        val newDeviceData = aProviderDeviceData()
        val generatedUuid = UUID.randomUUID()
        every { provider.getAllDevices() } returns listOf(newDeviceData).right()
        every { randomGenerator.uuid() } returns generatedUuid

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("a new device must carry the provider's model") {
            result.newDevices.single().model shouldBe newDeviceData.model
        }
    }

    @Test
    fun `execute() repopulates the model of an updated device from the provider data`() {
        // Given
        val providerDeviceData = aProviderDeviceData()
        val storedDevice = aDevice(
            providerId = providerDeviceData.deviceProviderId,
            provider = providerDeviceData.provider,
            status = DeviceStatus.PAIRED
        )
        devicesRepository.givenDevice(storedDevice)
        every { provider.getAllDevices() } returns listOf(providerDeviceData).right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("an updated device must carry the provider's model so a re-sync repopulates it") {
            result.updatedDevices.single().model shouldBe providerDeviceData.model
        }
    }

    @Test
    fun `execute() returns detached devices when a stored device is absent from all providers`() {
        // Given
        val storedDevice = aDevice(status = DeviceStatus.PAIRED)
        val expectedDetachedDevice = storedDevice.copy(status = DeviceStatus.DETACHED)
        devicesRepository.givenDevice(storedDevice)
        every { provider.getAllDevices() } returns emptyList<ProviderDeviceData>().right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        result.newDevices.shouldBeEmpty()
        result.updatedDevices.shouldBeEmpty()
        withClue("detachedDevices should contain the stored device marked as DETACHED") {
            result.detachedDevices.shouldContainExactly(expectedDetachedDevice)
        }
        withClue("the stored device should be updated as DETACHED") {
            devicesRepository.storedDevice(storedDevice.uuid) shouldBe expectedDetachedDevice
        }
    }

    @Test
    fun `execute() re-pairs a previously DETACHED device when a provider returns it again`() {
        // Given
        val providerDeviceData = aProviderDeviceData()
        val detachedDevice = aDevice(
            providerId = providerDeviceData.deviceProviderId,
            provider = providerDeviceData.provider,
            status = DeviceStatus.DETACHED
        )
        devicesRepository.givenDevice(detachedDevice)
        every { provider.getAllDevices() } returns listOf(providerDeviceData).right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        result.newDevices.shouldBeEmpty()
        withClue("detached device should be re-paired with status PAIRED") {
            result.updatedDevices.shouldContainExactly(
                detachedDevice.copy(
                    name = providerDeviceData.name,
                    status = DeviceStatus.PAIRED,
                    model = providerDeviceData.model
                )
            )
        }
        result.detachedDevices.shouldBeEmpty()
    }

    @Test
    fun `execute() correctly distributes devices across new, updated and detached with two providers`() {
        // Given
        val newDeviceData = aProviderDeviceData()
        val generatedUuid = UUID.randomUUID()
        val existingDeviceData = aProviderDeviceData()
        val storedMatchingDevice = aDevice(
            providerId = existingDeviceData.deviceProviderId,
            provider = existingDeviceData.provider,
            status = DeviceStatus.PAIRED
        )
        val storedOrphanDevice = aDevice(status = DeviceStatus.PAIRED)
        val providerA: DevicesProvider = mockk()
        val providerB: DevicesProvider = mockk()
        devicesRepository.givenDevice(storedMatchingDevice, storedOrphanDevice)
        every { providerA.getAllDevices() } returns listOf(newDeviceData).right()
        every { providerB.getAllDevices() } returns listOf(existingDeviceData).right()
        every { randomGenerator.uuid() } returns generatedUuid
        val sut = RefreshDevicesService(devicesRepository, setOf(providerA, providerB), randomGenerator)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("newDevices") {
            result.newDevices.shouldContainExactly(Device(uuid = generatedUuid, providerData = newDeviceData))
        }
        withClue("updatedDevices") {
            result.updatedDevices.shouldContainExactly(
                storedMatchingDevice.copy(
                    name = existingDeviceData.name,
                    status = DeviceStatus.PAIRED,
                    model = existingDeviceData.model
                )
            )
        }
        withClue("detachedDevices") {
            result.detachedDevices.shouldContainExactly(storedOrphanDevice.copy(status = DeviceStatus.DETACHED))
        }
    }

    @Test
    fun `execute() detaches the devices of a provider that throws and synchronizes the other providers`() {
        // Given
        val storedDeviceOfThrowingProvider = aDevice(status = DeviceStatus.PAIRED)
        val newDeviceData = aProviderDeviceData()
        val generatedUuid = UUID.randomUUID()
        val throwingProvider: DevicesProvider = mockk()
        val workingProvider: DevicesProvider = mockk()
        devicesRepository.givenDevice(storedDeviceOfThrowingProvider)
        every { throwingProvider.getAllDevices() } throws RuntimeException("provider driver failure")
        every { workingProvider.getAllDevices() } returns listOf(newDeviceData).right()
        every { randomGenerator.uuid() } returns generatedUuid
        val sut = RefreshDevicesService(devicesRepository, setOf(throwingProvider, workingProvider), randomGenerator)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("the device of the working provider should be registered as new") {
            result.newDevices.shouldContainExactly(Device(uuid = generatedUuid, providerData = newDeviceData))
        }
        withClue("the device of the throwing provider should be DETACHED") {
            result.detachedDevices.shouldContainExactly(
                storedDeviceOfThrowingProvider.copy(status = DeviceStatus.DETACHED)
            )
        }
    }

    @Test
    fun `execute() propagates an InterruptedException thrown by a provider`() {
        // Given
        every { provider.getAllDevices() } throws InterruptedException("synchronization thread interrupted")

        // When / Then
        shouldThrow<InterruptedException> { sut.execute() }
    }

    @Test
    fun `execute() propagates a CancellationException thrown by a provider`() {
        // Given
        every { provider.getAllDevices() } throws CancellationException("synchronization coroutine cancelled")

        // When / Then
        shouldThrow<CancellationException> { sut.execute() }
    }

    @Test
    fun `execute() omits a new device from the result when create() fails`() {
        // Given
        val newDeviceData = aProviderDeviceData()
        every { provider.getAllDevices() } returns listOf(newDeviceData).right()
        devicesRepository.givenCreateFails(newDeviceData)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        result.newDevices.shouldBeEmpty()
        result.updatedDevices.shouldBeEmpty()
        result.detachedDevices.shouldBeEmpty()
    }

    @Test
    fun `execute() continues persisting remaining new devices when one create() fails`() {
        // Given
        val failingDeviceData = aProviderDeviceData()
        val successDeviceData = aProviderDeviceData()
        val successUuid = UUID.randomUUID()
        every { provider.getAllDevices() } returns listOf(failingDeviceData, successDeviceData).right()
        every { randomGenerator.uuid() } returnsMany listOf(UUID.randomUUID(), successUuid)
        devicesRepository.givenCreateFails(failingDeviceData)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("only the successfully persisted device should be in newDevices") {
            result.newDevices.shouldContainExactly(Device(uuid = successUuid, providerData = successDeviceData))
        }
        withClue("the device after the failed create should still be stored") {
            devicesRepository.storedDevices().shouldContainExactly(
                Device(uuid = successUuid, providerData = successDeviceData)
            )
        }
    }

    @Test
    fun `execute() leaves out of detachedDevices a device whose update fails`() {
        // Given
        val storedDevice = aDevice(status = DeviceStatus.PAIRED)
        devicesRepository.givenDevice(storedDevice)
        every { provider.getAllDevices() } returns emptyList<ProviderDeviceData>().right()
        devicesRepository.givenUpdateFails(storedDevice.uuid)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("detachedDevices should not contain a device whose update failed") {
            result.detachedDevices.shouldBeEmpty()
        }
        result.newDevices.shouldBeEmpty()
        result.updatedDevices.shouldBeEmpty()
    }

    @Test
    fun `execute() treats a provider device with the same providerId but a different provider as a new device`() {
        // Given
        val netatmoDeviceData = aProviderDeviceData(provider = Provider.NETATMO)
        val storedSwitchbotDevice = aDevice(
            providerId = netatmoDeviceData.deviceProviderId,
            provider = Provider.SWITCHBOT
        )
        val generatedUuid = UUID.randomUUID()
        devicesRepository.givenDevice(storedSwitchbotDevice)
        every { provider.getAllDevices() } returns listOf(netatmoDeviceData).right()
        every { randomGenerator.uuid() } returns generatedUuid

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("NETATMO device with same providerId as an existing SWITCHBOT device should be treated as new") {
            result.newDevices.shouldContainExactly(Device(uuid = generatedUuid, providerData = netatmoDeviceData))
        }
    }

    @Test
    fun `execute() does not update a stored device when a different provider returns the same providerId`() {
        // Given
        val netatmoDeviceData = aProviderDeviceData(provider = Provider.NETATMO)
        val storedSwitchbotDevice = aDevice(
            providerId = netatmoDeviceData.deviceProviderId,
            provider = Provider.SWITCHBOT
        )
        devicesRepository.givenDevice(storedSwitchbotDevice)
        every { provider.getAllDevices() } returns listOf(netatmoDeviceData).right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("SWITCHBOT device must not appear in updatedDevices when only NETATMO returned the same providerId") {
            result.updatedDevices.shouldBeEmpty()
        }
    }

    @Test
    fun `execute() detaches a device when its provider doesn't return it even if another has the same providerId`() {
        // Given
        val sharedProviderId = aProviderDeviceData().deviceProviderId
        val storedSwitchbotDevice = aDevice(providerId = sharedProviderId, provider = Provider.SWITCHBOT)
        val netatmoDeviceData = aProviderDeviceData(providerId = sharedProviderId, provider = Provider.NETATMO)
        devicesRepository.givenDevice(storedSwitchbotDevice)
        every { provider.getAllDevices() } returns listOf(netatmoDeviceData).right()

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("SWITCHBOT device must appear in detachedDevices when SWITCHBOT did not return it") {
            result.detachedDevices.shouldContainExactly(storedSwitchbotDevice.copy(status = DeviceStatus.DETACHED))
        }
    }

    @Test
    fun `execute() leaves out of updatedDevices a device whose update fails`() {
        // Given
        val providerDeviceData = aProviderDeviceData()
        val storedDevice = aDevice(
            providerId = providerDeviceData.deviceProviderId,
            provider = providerDeviceData.provider,
            status = DeviceStatus.PAIRED
        )
        devicesRepository.givenDevice(storedDevice)
        every { provider.getAllDevices() } returns listOf(providerDeviceData).right()
        devicesRepository.givenUpdateFails(storedDevice.uuid)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("updatedDevices should not contain a device whose update failed") {
            result.updatedDevices.shouldBeEmpty()
        }
        result.newDevices.shouldBeEmpty()
        result.detachedDevices.shouldBeEmpty()
    }

    @Test
    fun `execute() logs the uuid and the failure of each update that fails`() {
        // Given
        val failingUpdateData = aProviderDeviceData()
        val succeedingUpdateData = aProviderDeviceData()
        val failingUpdateDevice = aDevice(
            providerId = failingUpdateData.deviceProviderId,
            provider = failingUpdateData.provider,
            status = DeviceStatus.PAIRED
        )
        val succeedingUpdateDevice = aDevice(
            providerId = succeedingUpdateData.deviceProviderId,
            provider = succeedingUpdateData.provider,
            status = DeviceStatus.PAIRED
        )
        val failingDetachDevice = aDevice(status = DeviceStatus.PAIRED)
        devicesRepository.givenDevice(failingUpdateDevice, succeedingUpdateDevice, failingDetachDevice)
        every { provider.getAllDevices() } returns listOf(failingUpdateData, succeedingUpdateData).right()
        devicesRepository.givenUpdateFails(failingUpdateDevice.uuid, failingDetachDevice.uuid)
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val logger = LoggerFactory.getLogger(RefreshDevicesService::class.java) as Logger
        logger.addAppender(appender)

        // When
        try {
            sut.execute()
        } finally {
            logger.detachAppender(appender)
        }

        // Then
        val warnings = appender.list.filter { it.level == Level.WARN }
        listOf(failingUpdateDevice, failingDetachDevice).forEach { device ->
            withClue("a failed update of ${device.uuid} should log one warning naming the uuid and the failure") {
                warnings.count {
                    it.formattedMessage.contains(device.uuid.toString()) &&
                        it.formattedMessage.contains("DeviceRepositoryError")
                } shouldBe 1
            }
        }
        withClue("the service should log one warning per failed update and none for a successful one") {
            warnings.size shouldBe 2
        }
    }

    @Test
    fun `execute() keeps updating the other devices when the update of one device fails`() {
        // Given
        val failingData = aProviderDeviceData()
        val succeedingData = aProviderDeviceData()
        val failingDevice = aDevice(
            providerId = failingData.deviceProviderId,
            provider = failingData.provider,
            status = DeviceStatus.PAIRED
        )
        val succeedingDevice = aDevice(
            providerId = succeedingData.deviceProviderId,
            provider = succeedingData.provider,
            status = DeviceStatus.PAIRED
        )
        val expectedUpdatedDevice = succeedingDevice.copy(
            name = succeedingData.name,
            status = DeviceStatus.PAIRED,
            model = succeedingData.model
        )
        devicesRepository.givenDevice(failingDevice, succeedingDevice)
        every { provider.getAllDevices() } returns listOf(failingData, succeedingData).right()
        devicesRepository.givenUpdateFails(failingDevice.uuid)

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("updatedDevices should contain only the device whose update succeeded") {
            result.updatedDevices.shouldContainExactly(expectedUpdatedDevice)
        }
        withClue("the device after the failed update should still be updated in the repository") {
            devicesRepository.storedDevice(succeedingDevice.uuid) shouldBe expectedUpdatedDevice
        }
    }
}
