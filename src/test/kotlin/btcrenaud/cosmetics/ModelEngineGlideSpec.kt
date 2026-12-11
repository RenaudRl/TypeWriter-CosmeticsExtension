package btcrenaud.cosmetics

import btcrenaud.cosmetics.modelengine.Glide
import btcrenaud.cosmetics.modelengine.GlidePoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe

/**
 * ModelEngine moves its model by position packets on an area_effect_cloud that the client does not interpolate (bench
 * 08/12: a FOLLOW fox stepping every 2 ticks): the glide a display would do over its teleport duration is done here.
 */
class ModelEngineGlideSpec : FunSpec({
    val origin = GlidePoint(0.0, 64.0, 0.0, 0f)

    test("a position glided over 2 ticks is reached in two equal steps, not one jump") {
        val target = GlidePoint(1.0, 64.0, 0.0, 0f)

        val first = Glide.at(origin).toward(target, ticks = 2).step(elapsedTicks = 1)
        val second = first.step(elapsedTicks = 1)

        first.at.x shouldBe (0.5 plusOrMinus 1e-9)
        second.at shouldBe target
        second.isMoving shouldBe false
    }

    test("a glide of 0 ticks places the model at once") {
        val target = GlidePoint(3.0, 65.0, -2.0, 90f)

        Glide.at(origin).toward(target, ticks = 0).at shouldBe target
    }

    test("a tick task that runs every few ticks still lands on time") {
        val target = GlidePoint(4.0, 64.0, 0.0, 0f)

        val glide = Glide.at(origin).toward(target, ticks = 4).step(elapsedTicks = 2)

        glide.at.x shouldBe (2.0 plusOrMinus 1e-9)
        glide.step(elapsedTicks = 5).at shouldBe target
    }

    test("a new position sent mid-glide starts from where the model is drawn") {
        val glide = Glide.at(origin).toward(GlidePoint(2.0, 64.0, 0.0, 0f), ticks = 2).step(elapsedTicks = 1)

        val redirected = glide.toward(GlidePoint(1.0, 64.0, 2.0, 0f), ticks = 2).step(elapsedTicks = 1)

        redirected.at.x shouldBe (1.0 plusOrMinus 1e-9)
        redirected.at.z shouldBe (1.0 plusOrMinus 1e-9)
    }

    test("the yaw turns the short way across the back") {
        val facingBack = origin.copy(yaw = 170f)

        val glide = Glide.at(facingBack).toward(facingBack.copy(yaw = -170f), ticks = 2).step(elapsedTicks = 1)

        glide.at.yaw shouldBe (180f plusOrMinus 1e-3f)
    }

    test("a model at rest does not move") {
        val rest = Glide.at(origin)

        rest.step(elapsedTicks = 3) shouldBe rest
        rest.isMoving shouldBe false
    }
})
