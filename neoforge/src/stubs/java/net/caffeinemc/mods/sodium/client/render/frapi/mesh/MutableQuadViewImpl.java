package net.caffeinemc.mods.sodium.client.render.frapi.mesh;

/** Stand-in for a face of Sodium on its way into the chunk. */
public abstract class MutableQuadViewImpl {
    public abstract float x(int vertex);

    public abstract float y(int vertex);

    public abstract float z(int vertex);

    public abstract int colorIndex();

    public abstract boolean hasShade();

    public abstract int lightmap(int vertex);

    public abstract MutableQuadViewImpl lightmap(int vertex, int light);
}
