package org.agrfesta.sh.api.utils

class FakeDevicesRepositoryContractTest : DevicesRepositoryContract() {
    override val sut = FakeDevicesRepository()
}
