package com.xuannguyen.phonewarranty.logic

import java.time.LocalDate

enum class DepositStatus(val label: String) { HOLDING("Đang giữ"), USED("Đã trừ vào đơn"), REFUNDED("Đã hoàn cọc"), FORFEITED("Mất cọc") }

/** Still holding but the agreed date has passed: the shop decides to extend, refund or keep the deposit. */
fun depositExpired(status: DepositStatus, holdUntil: Long, today: LocalDate): Boolean =
    status == DepositStatus.HOLDING && today.toEpochDay() > holdUntil
