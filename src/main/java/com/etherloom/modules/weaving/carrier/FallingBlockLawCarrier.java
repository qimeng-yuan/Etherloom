package com.etherloom.modules.weaving.carrier;

/**
 * Duck interface mixed into {@code FallingBlockEntity} so woven Block Laws
 * follow gravity-affected blocks (Sand, Gravel, Concrete Powder, Anvil, etc.) when they fall.
 */
public interface FallingBlockLawCarrier {

    int etherloom$getLawMask();

    void etherloom$setLawMask(int mask);
}
