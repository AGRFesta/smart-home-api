package org.agrfesta.sh.api.utils

class FakeSensorsCurrentReadingsRepositoryContractTest : SensorsCurrentReadingsRepositoryContract() {
    override val sut = FakeSensorsCurrentReadingsRepository()
}
