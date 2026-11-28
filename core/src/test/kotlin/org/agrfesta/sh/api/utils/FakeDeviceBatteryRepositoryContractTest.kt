package org.agrfesta.sh.api.utils

class FakeDeviceBatteryRepositoryContractTest : DeviceBatteryRepositoryContract() {
    override val sut = FakeDeviceBatteryRepository()
}
