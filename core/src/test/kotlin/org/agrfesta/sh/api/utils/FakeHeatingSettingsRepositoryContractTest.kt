package org.agrfesta.sh.api.utils

class FakeHeatingSettingsRepositoryContractTest : HeatingSettingsRepositoryContract() {
    override val sut = FakeHeatingSettingsRepository()
}
