package org.agrfesta.sh.api.utils

class FakeActuatorsAssignmentsRepositoryContractTest : ActuatorsAssignmentsRepositoryContract() {
    override val areas = FakeAreasRepository()
    override val devices = FakeDevicesRepository()
    override val sut = FakeActuatorsAssignmentsRepository(areas, devices)
}
