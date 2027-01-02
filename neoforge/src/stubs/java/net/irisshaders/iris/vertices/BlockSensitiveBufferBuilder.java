package net.irisshaders.iris.vertices;

/** Stand-in for what Iris adds to its buffers, before 1.8.13 also to those of Sodium. */
public interface BlockSensitiveBufferBuilder {
    void beginBlock(int block, byte fluid, byte emission, int x, int y, int z);

    void restoreBlock();
}
