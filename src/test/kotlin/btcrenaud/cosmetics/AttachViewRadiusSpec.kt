package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachBounds
import btcrenaud.cosmetics.attach.AttachVisibility
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.service.ActiveCosmetic
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import java.lang.reflect.Modifier
import java.util.UUID

/** A viewer is shown the attached cosmetics of a player only when that player is within the view radius. */
class AttachViewRadiusSpec : FunSpec({
    val owner = Vec3(100.0, 64.0, 100.0)

    fun viewerAt(dx: Double, dy: Double = 0.0, dz: Double = 0.0) = Vec3(owner.x + dx, owner.y + dy, owner.z + dz)

    test("a viewer inside the radius is shown the cosmetics, one outside is not") {
        AttachVisibility.inViewRadius(owner, viewerAt(10.0), radius = 48) shouldBe true
        AttachVisibility.inViewRadius(owner, viewerAt(47.9), radius = 48) shouldBe true
        AttachVisibility.inViewRadius(owner, viewerAt(48.1), radius = 48) shouldBe false
        AttachVisibility.inViewRadius(owner, viewerAt(-200.0, dz = 5.0), radius = 48) shouldBe false
    }

    test("the radius is a distance in space: the height counts as much as the ground") {
        AttachVisibility.inViewRadius(owner, viewerAt(0.0, dy = 40.0), radius = 48) shouldBe true
        AttachVisibility.inViewRadius(owner, viewerAt(0.0, dy = 60.0), radius = 48) shouldBe false
        // 30 and 30 on the ground are 42.4 blocks apart, 40 and 40 are 56.6.
        AttachVisibility.inViewRadius(owner, viewerAt(30.0, dz = 30.0), radius = 48) shouldBe true
        AttachVisibility.inViewRadius(owner, viewerAt(40.0, dz = 40.0), radius = 48) shouldBe false
    }

    test("a viewer standing on the owner is always inside") {
        AttachVisibility.inViewRadius(owner, owner, radius = AttachBounds.VIEW_RADIUS.first) shouldBe true
    }

    test("an owner whose position is not published yet is not drawn to a viewer") {
        AttachVisibility.inViewRadius(owner = null, viewer = owner, radius = 48) shouldBe false
    }

    test("a radius written by hand outside the design bounds is brought back inside them") {
        // Below the lower bound the bound applies: 16 blocks, not 0.
        AttachVisibility.inViewRadius(owner, viewerAt(10.0), radius = 0) shouldBe true
        AttachVisibility.inViewRadius(owner, viewerAt(20.0), radius = -5) shouldBe false
        // Above the upper bound too: 128 blocks, not 10 000.
        AttachVisibility.inViewRadius(owner, viewerAt(120.0), radius = 10_000) shouldBe true
        AttachVisibility.inViewRadius(owner, viewerAt(130.0), radius = 10_000) shouldBe false
    }

    test("the owner publishes its position as an immutable value in a volatile field, which a viewer on another thread may read") {
        val active = ActiveCosmetic("id", mockk(), emptyList(), CosmeticDefinitionEntry(), UUID.randomUUID(), 5, rig = null)
        active.ownerPosition shouldBe null

        active.publishOwnerPosition(PlayerPose(1.0, 2.0, 3.0, 90f))

        active.ownerPosition shouldBe Vec3(1.0, 2.0, 3.0)
        Modifier.isVolatile(ActiveCosmetic::class.java.getDeclaredField("ownerPosition").modifiers) shouldBe true
    }
})
