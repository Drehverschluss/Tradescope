package net.irisshaders.iris.vertices.sodium.terrain;

/** Stand-in for what Iris adds to the block renderer of Sodium. */
public interface VertexEncoderInterface {
    void beginBlock(int block, byte fluid, byte emission, int x, int y, int z);

    void restoreBlock();
}
