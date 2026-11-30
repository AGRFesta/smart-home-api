package org.agrfesta.sh.api.utils

class FakeSensorsAssignmentsRepositoryContractTest : SensorsAssignmentsRepositoryContract() {
    override val areas = FakeAreasRepository()
    override val devices = FakeDevicesRepository()
    override val sut = FakeSensorsAssignmentsRepository(areas, devices)
}
