package com.thenathe.litelights.render.feature.water;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.config.DimensionOptions.Aspect;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.api.RenderFeatureStatus;
import com.thenathe.litelights.render.frame.DimensionGate;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FogType;
import org.jspecify.annotations.Nullable;

/**
 * The water the camera is in, when it is a small body of its own: a fish tank, a pool, a pond
 * (water-124). Seen from inside one, the world outside is drawn as from the air, with LiteLights'
 * fog and effects as they are outside, and only the stretch of each line of sight inside the water
 * takes the water's fog (CameraWaterFog). Before, the whole view took the underwater look, so from
 * inside a tank everything outside lost its fog and effects. A larger body (a lake, the sea) keeps
 * the underwater look.
 *
 * <p>Everything that asks whether the camera is under water asks {@link #seenFluid} instead of the
 * camera directly; vanilla's fog does too (mixin.water.FogRendererCameraWaterMixin), so it is the
 * air's in a small body.
 */
public final class CameraWaterBody {
    /** A small body holds at most this many blocks of water: a tank 12 blocks wide each way. */
    static final int MAX_BLOCKS = 1728;
    /** And reaches no further than this across on any axis. */
    static final int MAX_SPAN = 24;
    /** While the camera stays in one block, the body is measured again this often, in ticks. */
    private static final int RECHECK_TICKS = 10;
    /** The deepest water over the eye {@link #waterOverEye} reads; past it every look is fully fogged anyway. */
    static final int MOST_WATER_OVER_EYE = 64;
    private static final double LEAST_WATER_OVER_EYE = 0.05;

    private static final CameraWaterBody INSTANCE = new CameraWaterBody();

    private final WaterBodyFill fill = new WaterBodyFill(MAX_BLOCKS, MAX_SPAN);
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private boolean small;
    private @Nullable ClientLevel checkedLevel;
    private @Nullable BlockPos checkedBlock;
    private long checkedTick;

    private CameraWaterBody() {
    }

    public static CameraWaterBody get() {
        return INSTANCE;
    }

    /** Client tick: measures the water round the camera when it has moved or a little time has passed. */
    void tick(Minecraft minecraft) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        ClientLevel level = minecraft.level;
        Camera camera = minecraft.gameRenderer.mainCamera();
        if (level == null || !camera.isInitialized() || camera.getFogType() != FogType.WATER
            || !DimensionGate.allows(Aspect.EFFECTS) || !RenderFeatureStatus.mayRun(RenderFeature.CAMERA_WATER_FOG)) {
            small = false;
            checkedBlock = null;
            return;
        }
        BlockPos block = camera.blockPosition();
        long tick = level.getGameTime();
        if (level == checkedLevel && block.equals(checkedBlock) && tick - checkedTick < RECHECK_TICKS && tick >= checkedTick) {
            return;
        }
        checkedLevel = level;
        checkedBlock = block.immutable();
        checkedTick = tick;
        small = fill.fill(block.getX(), block.getY(), block.getZ(),
            (x, y, z) -> level.getFluidState(cursor.set(x, y, z)).is(FluidTags.WATER));
    }

    /** True while the camera is in a small body of water. */
    public boolean small() {
        return small;
    }

    /**
     * The fluid the camera counts as in for the look of the frame: none in a small body of water,
     * whose water CameraWaterFog lays over the view instead; otherwise the camera's own.
     */
    public FogType seenFluid(FogType cameraFluid) {
        return cameraFluid == FogType.WATER && small ? FogType.NONE : cameraFluid;
    }

    /**
     * How far the water's surface lies over the eye, in blocks, while the frame has the underwater
     * look (the camera in a lake or the sea, not a small body); 0 otherwise. Read up the camera's
     * own column to the top of its water, at most {@link #MOST_WATER_OVER_EYE} blocks: what lies
     * beyond the surface (the clouds) is seen through this much water straight up, and through
     * more of it the lower it lies (render.feature.clouds.LayeredDraw). Render thread.
     */
    public float waterOverEye(Camera camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !camera.isInitialized() || seenFluid(camera.getFogType()) != FogType.WATER) {
            return 0.0f;
        }
        double eyeY = camera.position().y;
        BlockPos eye = camera.blockPosition();
        BlockPos.MutableBlockPos column = eye.mutable();
        double surface = eyeY;
        for (int above = 0; above <= MOST_WATER_OVER_EYE; above++) {
            column.setY(eye.getY() + above);
            var fluid = level.getFluidState(column);
            if (!fluid.is(FluidTags.WATER)) {
                break;
            }
            surface = column.getY() + fluid.getHeight(level, column);
        }
        // Never quite 0 under water, which reads as out of it: an eye just under the surface (whose
        // height the camera reads a little differently) is still under it.
        return (float) Math.clamp(surface - eyeY, LEAST_WATER_OVER_EYE, MOST_WATER_OVER_EYE);
    }

    /** The body's box in block coordinates, while {@link #small()}: its lowest corner, and one past its highest. */
    int lowX() {
        return fill.minX();
    }

    int lowY() {
        return fill.minY();
    }

    int lowZ() {
        return fill.minZ();
    }

    int highX() {
        return fill.maxX() + 1;
    }

    int highY() {
        return fill.maxY() + 1;
    }

    int highZ() {
        return fill.maxZ() + 1;
    }
}
