package dev.arcanum.irons.client.manafamiliar;

/** A single renderer owns both empty hands during the familiar's affectionate idle. */
public final class ManaFamiliarHandRenderPolicy {
    public record Context(boolean playerRenderable, boolean handsFree, boolean playerIdle,
                          boolean screenClosed, boolean firstPerson, boolean attachedCamera,
                          boolean nativePlayerRenderer, boolean petting, float blend) {}

    public static boolean ownsPetHands(Context context) {
        return context.playerRenderable() && context.handsFree() && context.playerIdle()
                && context.screenClosed() && context.firstPerson() && context.attachedCamera()
                && context.nativePlayerRenderer() && context.petting()
                && Float.isFinite(context.blend()) && context.blend() >= 0.001F;
    }

    private ManaFamiliarHandRenderPolicy() {}
}
