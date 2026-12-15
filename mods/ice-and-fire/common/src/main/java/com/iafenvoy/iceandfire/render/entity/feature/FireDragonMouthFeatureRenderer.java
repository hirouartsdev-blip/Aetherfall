package com.iafenvoy.iceandfire.render.entity.feature;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.FireDragonEntity;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import com.iafenvoy.uranus.client.model.TabulaModel;
import com.iafenvoy.uranus.client.model.TabulaModelRenderUtils;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Captures existing animated geometry; it draws nothing and never changes a model part. */
public final class FireDragonMouthFeatureRenderer<T extends DragonBaseEntity> extends FeatureRenderer<T, TabulaModel<T>> {
    private static final Map<Integer, Attachment> ATTACHMENTS = new HashMap<>();
    private static ClientWorld cachedWorld;
    private T renderingDragon;
    private Matrix4f inverseIncoming;

    public FireDragonMouthFeatureRenderer(MobEntityRenderer<T, TabulaModel<T>> renderer) {
        super(renderer);
    }

    public void begin(T dragon, Matrix4f inverseIncoming) {
        this.renderingDragon = dragon;
        this.inverseIncoming = inverseIncoming;
    }

    public void end() {
        this.renderingDragon = null;
        this.inverseIncoming = null;
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertices, int light, T dragon, float limbSwing,
                       float limbSwingAmount, float tickDelta, float age, float yaw, float pitch) {
        if (!(dragon instanceof FireDragonEntity fire) || dragon != this.renderingDragon || this.inverseIncoming == null
                || !(dragon.getWorld() instanceof ClientWorld world)) return;
        if (cachedWorld != world) { ATTACHMENTS.clear(); cachedWorld = world; }
        if (!fire.isBreathingFire() || fire.isModelDead()) { ATTACHMENTS.remove(fire.getId()); return; }
        TabulaModel<T> model = this.getContextModel();
        AdvancedModelBox upper = model.getCube("HeadFront");
        AdvancedModelBox jaw = model.getCube("Jaw");
        if (upper == null || jaw == null || upper.cubeList.isEmpty() || jaw.cubeList.isEmpty()) return;
        Matrix4f entityTransform = new Matrix4f(this.inverseIncoming).mul(matrices.peek().getPositionMatrix());
        Vec3d base = fire.getLerpedPos(tickDelta);
        Vec3d upperLip = geometryPoint(entityTransform, upper, false).add(base);
        Vec3d lowerLip = geometryPoint(entityTransform, jaw, true).add(base);
        Vec3d mouth = upperLip.add(lowerLip).multiply(0.5);
        if (!Double.isFinite(mouth.lengthSquared())) return;
        ATTACHMENTS.put(fire.getId(), new Attachment(fire.getUuid(), world.getTime(), mouth,
                upperLip, lowerLip, jaw.rotateAngleX));
        // Bound memory even if numerous dragons stop rendering at once.
        if (ATTACHMENTS.size() > 128) ATTACHMENTS.entrySet().removeIf(e -> world.getTime() - e.getValue().tick() > 3);
    }

    private static Vec3d geometryPoint(Matrix4f entityTransform, AdvancedModelBox part, boolean lowerJaw) {
        TabulaModelRenderUtils.ModelBox box = part.cubeList.getFirst();
        MatrixStack chain = new MatrixStack();
        List<AdvancedModelBox> parents = new ArrayList<>();
        for (AdvancedModelBox current = part; current != null; current = current.getParent()) parents.add(current);
        for (int i = parents.size() - 1; i >= 0; i--) {
            AdvancedModelBox current = parents.get(i);
            current.translateAndRotate(chain);
            // AdvancedModelBox.render cancels a parent's scale before rendering its children.
            if (i > 0 && !current.scaleChildren)
                chain.scale(1 / Math.max(current.scaleX, 1.0E-4F), 1 / Math.max(current.scaleY, 1.0E-4F), 1 / Math.max(current.scaleZ, 1.0E-4F));
        }
        float x = (box.posX1 + box.posX2) * 0.5F / 16;
        float y = (lowerJaw ? box.posY1 : box.posY2) / 16;
        // Slightly inside each lip, rather than ahead of the face or above the snout.
        float z = (box.posZ1 + Math.min(0.35F, (box.posZ2 - box.posZ1) * 0.1F)) / 16;
        Vector3f point = new Matrix4f(entityTransform).mul(chain.peek().getPositionMatrix()).transformPosition(new Vector3f(x, y, z));
        return new Vec3d(point.x, point.y, point.z);
    }

    public static Attachment attachmentFor(FireDragonEntity dragon) {
        if (dragon.getWorld() != cachedWorld) return null;
        Attachment attachment = ATTACHMENTS.get(dragon.getId());
        return attachment != null && attachment.dragonUuid().equals(dragon.getUuid())
                && cachedWorld.getTime() - attachment.tick() <= 3 ? attachment : null;
    }

    public record Attachment(UUID dragonUuid, long tick, Vec3d mouth, Vec3d upperLip, Vec3d lowerLip, float jawAngle) { }
}
