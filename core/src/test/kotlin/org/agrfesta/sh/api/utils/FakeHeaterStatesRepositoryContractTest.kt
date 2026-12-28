package org.agrfesta.sh.api.utils

class FakeHeaterStatesRepositoryContractTest : HeaterStatesRepositoryContract() {
    override val devices = FakeDevicesRepository()
    override val sut = FakeHeaterStatesRepository(devices)
}
