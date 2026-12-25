// v2026.12.25
package androidx.annotation

import kotlin.reflect.KClass

@Retention(AnnotationRetention.SOURCE) annotation class RequiresApi(val value: Int = 1, val api: Int = 1)

@Retention(AnnotationRetention.SOURCE)
@Target(
    AnnotationTarget.TYPE,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.CLASS,
)
annotation class OptIn(vararg val markerClass: KClass<out Annotation>)

@Retention(AnnotationRetention.SOURCE) annotation class Keep

@Retention(AnnotationRetention.SOURCE) annotation class WorkerThread

@Retention(AnnotationRetention.SOURCE) annotation class MainThread
