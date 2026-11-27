package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.AppUser

val AppUser.isOwner get() = role == AppUser.OWNER

/** Staff never see cost, margin or profit. Null (previews, tests) means the owner's view. */
val AppUser?.canSeeCost get() = this == null || isOwner

/** PIN identifies the person, so it must be unique among active users. */
fun userForPin(users: List<AppUser>, pin: String): AppUser? = users.firstOrNull { it.active && pinMatches(pin, it.salt, it.hash) }

fun newUser(name: String, role: String, pin: String): AppUser = newSalt().let { AppUser(name = name.trim(), role = role, salt = it, hash = hashPin(pin, it)) }

/** Before 0.8 the device PIN lived in prefs; it becomes the shop owner's PIN unchanged. */
fun legacyOwner(salt: String, hash: String) = AppUser(name = "Chủ shop", role = AppUser.OWNER, salt = salt, hash = hash)
