package com.bigong.oguri.data.local

interface TravelRecoveryStorage {
    fun <Result> access(block: (String?, (String?) -> Unit) -> Result): Result
}

internal enum class TravelRecoveryFile { PLAN, LEDGER }

internal expect fun travelRecoveryStorage(file: TravelRecoveryFile = TravelRecoveryFile.PLAN): TravelRecoveryStorage
