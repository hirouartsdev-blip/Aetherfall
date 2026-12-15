package dev.arcanum.irons.nativeportal;

/** Shared by server pair data and each synchronized native entity. */
public interface PortalSizeCarrier {
    boolean arcanum$isTunedPortal();
    float arcanum$getPortalSize();
    void arcanum$configurePortalSize(float size);
}
