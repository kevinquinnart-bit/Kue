// v2026.12.25
package com.google.android.gms.common.api

class Scope(val scopeUri: String)

class Status(val statusCode: Int, val statusMessage: String?)

class ApiException(val status: Status) : Exception(status.statusCode.toString() + ": " + (status.statusMessage ?: "")) {
    val statusCode: Int
        get() = status.statusCode
}
