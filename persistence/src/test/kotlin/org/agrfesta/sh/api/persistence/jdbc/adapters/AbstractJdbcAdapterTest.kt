package org.agrfesta.sh.api.persistence.jdbc.adapters

import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.MockkSpyBean
import org.agrfesta.sh.api.CleanSmartHomeDatabase
import org.agrfesta.sh.api.TestContainersConfig
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.persistence.jdbc.repositories.ActuatorsAssignmentsJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.AlertsJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.AreaHeatingProfilesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.AreasJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.AreasWithDevicesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.DeviceViewJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.DevicesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.HeaterStatesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.HeatingProfilesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.NotificationsJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.PropertyJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.SensorsAssignmentsJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.SensorsHistoryDataJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.TemperatureIntervalRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.TemperatureSettingRepository
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.junit.jupiter.SpringExtensionConfig

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(
    TestContainersConfig::class,
    // DAO implementations
    AreasJdbcAdapter::class,
    DevicesJdbcAdapter::class,
    AlertsJdbcAdapter::class,
    PersistedNotificationDispatcher::class,
    NotificationsJdbcAdapter::class,
    SensorsAssignmentsJdbcAdapter::class,
    ActuatorsAssignmentsJdbcAdapter::class,
    TemperatureSettingsJdbcAdapter::class,
    HeatingProfilesJdbcAdapter::class,
    AreaHeatingProfilesJdbcAdapter::class,
    HeaterStatesJdbcAdapter::class,
    AreasWithDevicesRepositoryJdbcImpl::class,
    DeviceViewRepositoryJdbcImpl::class,
    PropertyJdbcAdapter::class,
    SensorsHistoryDataJdbcAdapter::class,
    // Repositories
    AreasJdbcRepository::class,
    DevicesJdbcRepository::class,
    AlertsJdbcRepository::class,
    NotificationsJdbcRepository::class,
    DeviceViewJdbcRepository::class,
    SensorsAssignmentsJdbcRepository::class,
    ActuatorsAssignmentsJdbcRepository::class,
    TemperatureSettingRepository::class,
    TemperatureIntervalRepository::class,
    HeatingProfilesJdbcRepository::class,
    AreaHeatingProfilesJdbcRepository::class,
    HeaterStatesJdbcRepository::class,
    AreasWithDevicesJdbcRepository::class,
    PropertyJdbcRepository::class,
    SensorsHistoryDataJdbcRepository::class
)
@CleanSmartHomeDatabase
// Injects the enclosing instance of a @Nested class under its own class name, so the transaction
// proxy creator, which @JdbcTest's @Transactional triggers, leaves the test instance unproxied.
@SpringExtensionConfig(useTestClassScopedExtensionContext = true)
abstract class AbstractJdbcAdapterTest {

    @MockkSpyBean protected lateinit var areasRepo: AreasJdbcRepository
    @MockkSpyBean protected lateinit var devicesRepo: DevicesJdbcRepository
    @MockkSpyBean protected lateinit var alertsRepo: AlertsJdbcRepository
    @MockkSpyBean protected lateinit var notificationsRepo: NotificationsJdbcRepository
    @MockkSpyBean protected lateinit var sensorsAssignmentsRepo: SensorsAssignmentsJdbcRepository
    @MockkSpyBean protected lateinit var actuatorsAssignmentsRepo: ActuatorsAssignmentsJdbcRepository
    @MockkSpyBean protected lateinit var tempSettingsRepo: TemperatureSettingRepository
    @MockkSpyBean protected lateinit var tempIntervalsRepo: TemperatureIntervalRepository
    @MockkSpyBean protected lateinit var heatingProfilesRepo: HeatingProfilesJdbcRepository
    @MockkSpyBean protected lateinit var areaHeatingProfilesRepo: AreaHeatingProfilesJdbcRepository
    @MockkSpyBean protected lateinit var heaterStatesRepo: HeaterStatesJdbcRepository
    @MockkSpyBean protected lateinit var areasWithDevicesRepo: AreasWithDevicesJdbcRepository
    @MockkSpyBean protected lateinit var deviceViewRepo: DeviceViewJdbcRepository
    @MockkSpyBean protected lateinit var propertyRepo: PropertyJdbcRepository
    @MockkSpyBean protected lateinit var historyDataRepository: SensorsHistoryDataJdbcRepository

    @MockkBean protected lateinit var timeProvider: TimeProvider
}
