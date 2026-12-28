package org.agrfesta.sh.api.utils

class FakeHeatingProfilesRepositoryContractTest : HeatingProfilesRepositoryContract() {
    override val sut = FakeHeatingProfilesRepository()
}
