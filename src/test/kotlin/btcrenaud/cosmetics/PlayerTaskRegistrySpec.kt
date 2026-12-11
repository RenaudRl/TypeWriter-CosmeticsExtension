package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.PlayerTaskRegistry
import btcrenaud.cosmetics.service.RepeatingHandle
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.UUID

/**
 * the tasks of a player are restarted after a respawn, and the retirement of the old ones, which the
 * scheduler may report late, must not stop the new ones.
 */
class PlayerTaskRegistrySpec : FunSpec({
    class Task : RepeatingHandle {
        var cancelled = false
        override fun cancel() {
            cancelled = true
        }
    }

    val id = UUID.randomUUID()

    test("a player gets one set of tasks, a second registration is refused and cancels nothing") {
        val registry = PlayerTaskRegistry()
        val first = Task()

        registry.register(id, listOf(first)) shouldBe true
        registry.register(id, listOf(Task())) shouldBe false

        first.cancelled shouldBe false
        registry.contains(id) shouldBe true
    }

    test("a respawn stops the old tasks, and the player can then be registered again") {
        val registry = PlayerTaskRegistry()
        val old = Task()
        registry.register(id, listOf(old))

        registry.stop(id) shouldBe true
        val renewed = Task()

        old.cancelled shouldBe true
        registry.register(id, listOf(renewed)) shouldBe true
        renewed.cancelled shouldBe false
    }

    test("the late retirement of the old tasks leaves the renewed ones running") {
        val registry = PlayerTaskRegistry()
        val old = listOf(Task())
        val renewed = listOf(Task())
        registry.register(id, old)
        registry.stop(id)
        registry.register(id, renewed)

        registry.retire(id, old) shouldBe false

        renewed.single().cancelled shouldBe false
        registry.contains(id) shouldBe true
    }

    test("the retirement of the tasks that are registered cancels them and forgets the player") {
        val registry = PlayerTaskRegistry()
        val tasks = listOf(Task(), Task())
        registry.register(id, tasks)

        registry.retire(id, tasks) shouldBe true

        tasks.all { it.cancelled } shouldBe true
        registry.contains(id) shouldBe false
    }

    test("stopping a player who has no task does nothing, and an unload stops everyone") {
        val registry = PlayerTaskRegistry()
        registry.stop(id) shouldBe false
        val a = Task()
        val b = Task()
        registry.register(UUID.randomUUID(), listOf(a))
        registry.register(UUID.randomUUID(), listOf(b))

        registry.stopAll()

        (a.cancelled && b.cancelled) shouldBe true
    }
})
