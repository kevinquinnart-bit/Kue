// v2026.12.25
package androidx.health.connect.client.permission

import androidx.health.connect.client.records.Record
import kotlin.reflect.KClass
import kue.parts.HealthDoor

object HealthPermission {
    fun getReadPermission(of: KClass<out Record>): String = HealthDoor.permission(false, of)

    fun getWritePermission(of: KClass<out Record>): String = HealthDoor.permission(true, of)
}
