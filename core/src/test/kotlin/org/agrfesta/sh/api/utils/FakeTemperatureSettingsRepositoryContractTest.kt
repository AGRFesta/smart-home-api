package org.agrfesta.sh.api.utils

class FakeTemperatureSettingsRepositoryContractTest : TemperatureSettingsRepositoryContract() {
    override val areas = FakeAreasRepository()
    override val sut = FakeTemperatureSettingsRepository(areas)
}
