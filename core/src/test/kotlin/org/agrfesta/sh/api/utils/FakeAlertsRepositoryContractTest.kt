package org.agrfesta.sh.api.utils

class FakeAlertsRepositoryContractTest : AlertsRepositoryContract() {
    override val sut = FakeAlertsRepository()
}
