package btcrenaud.cosmetics.service

import java.lang.reflect.Method
import java.util.UUID

/**
 * Shows an entity to, or hides it from, one more viewer. `FakeEntity` has no such call, so the entity is asked for it
 * by name (EntityLib is an implementation detail of EntityExtension): first a public `addViewer(UUID)` or
 * `removeViewer(UUID)` of the entity itself (BetterModel entities have one), then the same call on the client entity it
 * wraps. EntityExtension keeps that one in `protected val entity by lazy`, which the JVM sees as the method
 * `getEntity()` and a field `entity$delegate`, never a field `entity`.
 */
internal object ViewerBridge {

    /** Returns false when [entity] has no way to take a viewer, so the caller can say so; failures of the call itself are thrown. */
    fun invoke(entity: Any, methodName: String, viewerId: UUID): Boolean {
        val target = entity.takingViewers(methodName) ?: wrapped(entity)?.takingViewers(methodName) ?: return false
        target.second.invoke(target.first, viewerId)
        return true
    }

    private fun Any.takingViewers(methodName: String): Pair<Any, Method>? =
        runCatching { javaClass.getMethod(methodName, UUID::class.java) }.getOrNull()?.let { this to it }

    private fun wrapped(entity: Any): Any? {
        var type: Class<*>? = entity.javaClass
        while (type != null) {
            val getter = type.declaredMethods.firstOrNull { it.name == "getEntity" && it.parameterCount == 0 }
            if (getter != null) {
                getter.isAccessible = true
                return getter.invoke(entity)
            }
            type = type.superclass
        }
        return null
    }
}
