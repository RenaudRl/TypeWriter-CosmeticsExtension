package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.ServedPlanMemo
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.UUID

/** The plan of the attached categories served to a player is worked out once, not at each tick, and again when what it depends on changes. */
class ServedPlanMemoSpec : FunSpec({
    val player = UUID.nameUUIDFromBytes("player".toByteArray())
    val active = mapOf("hat" to "drone", "back" to "bag")
    val renderable = mapOf("hat" to "drone")

    // The tracking task of one player: asks the memo, and works the plan out (counted) when it has none.
    class Tick(val memo: ServedPlanMemo = ServedPlanMemo()) {
        var computed = 0

        fun plan(active: Map<String, String>, renderable: Map<String, String>, drawn: Boolean = true, cap: Int = 8, worn: Long = 0): Map<String, String> =
            memo.cached(player, active, renderable, drawn, cap, worn) ?: renderable.also {
                computed++
                memo.store(player, active, renderable, drawn, cap, worn, it)
            }
    }

    test("perf: the plan of a player who changes nothing is worked out once in 200 ticks, where it was worked out at each tick") {
        val tick = Tick()

        // The maps of the tracking task are new objects at each tick, with the same content.
        repeat(200) { tick.plan(active.toMap(), renderable.toMap()) }

        tick.computed shouldBe 1
    }

    test("a change of the active cosmetics, of the ones drawn, of the visibility, of the cap or of a worn item works the plan out again") {
        val tick = Tick()
        tick.plan(active, renderable)

        tick.plan(active + ("feet" to "boots"), renderable)
        tick.plan(active + ("feet" to "boots"), renderable + ("hat" to "crown"))
        tick.plan(active + ("feet" to "boots"), renderable + ("hat" to "crown"), drawn = false)
        tick.plan(active + ("feet" to "boots"), renderable + ("hat" to "crown"), drawn = false, cap = 4)
        tick.plan(active + ("feet" to "boots"), renderable + ("hat" to "crown"), drawn = false, cap = 4, worn = 1)

        tick.computed shouldBe 6
    }

    test("each player has his own plan, and a forgotten player is worked out again") {
        val tick = Tick()
        val other = UUID.nameUUIDFromBytes("other".toByteArray())
        tick.plan(active, renderable)

        tick.memo.cached(other, active, renderable, true, 8, 0) shouldBe null
        tick.memo.forget(player)
        tick.plan(active, renderable)

        tick.computed shouldBe 2
    }
})