package com.etherloom.modules.weaving.carrier;

/**
 * Duck interface mixed into {@code PistonMovingBlockEntity} so woven Block Laws
 * travel with blocks pushed or pulled by vanilla pistons.
 */
public interface PistonLawCarrier {

    int etherloom$getLawMask();

    void etherloom$setLawMask(int mask);
}
