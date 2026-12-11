package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachBudget
import btcrenaud.cosmetics.attach.AttachRequest
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** categories are served by increasing priority until the cap of attached entities per player is reached. */
class AttachBudgetSpec : FunSpec({
    fun request(key: String, priority: Int, cost: Int) = AttachRequest(key, priority, cost)

    test("3.9 everything is drawn while the total cost stays within the cap") {
        val served = AttachBudget.serve(listOf(request("orbs", 2, 3), request("cloud", 1, 2), request("pack", 3, 1)), max = 8)

        served.granted shouldBe setOf("orbs", "cloud", "pack")
        served.refused shouldBe emptyList()
    }

    test("3.9 the cap is the default 8 entities: 7 fit, and one more category of 3 does not") {
        val requests = listOf(request("cloud", 1, 2), request("orbs", 2, 3), request("pack", 3, 1), request("star", 4, 1), request("more_orbs", 5, 3))

        val served = AttachBudget.serve(requests, max = 8)

        served.granted shouldBe setOf("cloud", "orbs", "pack", "star")
        served.refused shouldBe listOf("more_orbs")
    }

    test("3.9 the category of the lowest priority number is served first, whatever the order of the request") {
        val served = AttachBudget.serve(listOf(request("late", 9, 4), request("early", 1, 4), request("middle", 5, 4)), max = 8)

        served.granted shouldBe setOf("early", "middle")
        served.refused shouldBe listOf("late")
    }

    test("3.9 two categories of the same priority are served in the order of their key, so the result never flickers") {
        val a = AttachBudget.serve(listOf(request("zeta", 1, 5), request("alpha", 1, 5)), max = 8)
        val b = AttachBudget.serve(listOf(request("alpha", 1, 5), request("zeta", 1, 5)), max = 8)

        a.granted shouldBe setOf("alpha")
        b.granted shouldBe a.granted
        a.refused shouldBe listOf("zeta")
    }

    test("3.9 a category that does not fit is refused, and a later cheaper one that fits is still drawn") {
        val served = AttachBudget.serve(listOf(request("a", 1, 6), request("big", 2, 4), request("small", 3, 2)), max = 8)

        served.granted shouldBe setOf("a", "small")
        served.refused shouldBe listOf("big")
    }

    test("3.9 a category dearer than the whole cap is never drawn") {
        AttachBudget.serve(listOf(request("orbs", 1, 8)), max = 4).refused shouldBe listOf("orbs")
    }

    test("3.9 the cap read from the settings is kept inside 1 to 32") {
        AttachBudget.serve(listOf(request("a", 1, 1), request("b", 2, 1)), max = 0).granted shouldBe setOf("a")
        AttachBudget.serve((1..40).map { request("c$it", it, 1) }, max = 1000).granted.size shouldBe 32
    }

    test("3.9 nothing requested, nothing served") {
        AttachBudget.serve(emptyList(), max = 8).granted shouldBe emptySet()
    }
})
