package com.xuannguyen.phonewarranty.data

/** Name of whoever unlocked the app; DAOs stamp it as byUser on sales, payments, repairs, deposits and day closes. */
object Session {
    @Volatile var userName: String? = null
}
