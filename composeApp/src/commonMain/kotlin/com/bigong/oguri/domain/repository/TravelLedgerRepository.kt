package com.bigong.oguri.domain.repository

import com.bigong.oguri.domain.model.TravelLedger
import com.bigong.oguri.domain.model.TravelLedgerCommand
import com.bigong.oguri.domain.model.TravelLedgerLeavePreview
import com.bigong.oguri.domain.model.TravelLedgerMutation
import com.bigong.oguri.domain.model.TravelLedgerRate

internal interface TravelLedgerRepository {
    suspend fun load(planId: String): TravelLedger
    suspend fun cached(planId: String): TravelLedger?
    suspend fun rate(planId: String, currency: String): TravelLedgerRate
    suspend fun change(planId: String, command: TravelLedgerCommand): TravelLedgerMutation
    suspend fun pending(planId: String): TravelLedgerCommand?
    suspend fun leavePreview(planId: String): TravelLedgerLeavePreview
    suspend fun forget(planId: String)
}
