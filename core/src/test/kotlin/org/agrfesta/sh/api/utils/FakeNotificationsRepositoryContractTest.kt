package org.agrfesta.sh.api.utils

class FakeNotificationsRepositoryContractTest : NotificationsRepositoryContract() {
    override val alerts = FakeAlertsRepository()
    override val sut = FakeNotificationsRepository(alerts)
    override val dispatcher = sut
}
