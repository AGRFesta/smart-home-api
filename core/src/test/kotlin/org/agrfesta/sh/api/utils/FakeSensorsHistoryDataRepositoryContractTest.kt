package org.agrfesta.sh.api.utils

class FakeSensorsHistoryDataRepositoryContractTest : SensorsHistoryDataRepositoryContract() {
    override val devices = FakeDevicesRepository()
    override val sut = FakeSensorsHistoryDataRepository(devices)
}
