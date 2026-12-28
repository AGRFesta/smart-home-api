package org.agrfesta.sh.api.utils

class FakeAreaHeatingProfilesRepositoryContractTest : AreaHeatingProfilesRepositoryContract() {
    override val areas = FakeAreasRepository()
    override val profiles = FakeHeatingProfilesRepository()
    override val sut = FakeAreaHeatingProfilesRepository(areas, profiles)
}
