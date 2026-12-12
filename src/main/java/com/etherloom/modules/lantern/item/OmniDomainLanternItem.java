package com.etherloom.modules.lantern.item;

import com.etherloom.modules.lantern.fuel.LanternFuelType;

/**
 * Special Omni-Domain Lantern fueled exclusively by Ether Amalgam,
 * simultaneously projecting all base light domain effects at once.
 */
public class OmniDomainLanternItem extends DomainLanternItem {

    public OmniDomainLanternItem(Settings settings) {
        super(settings);
    }

    @Override
    public boolean supportsFuel(LanternFuelType fuelType) {
        return fuelType.isOmniOnly();
    }

    @Override
    protected String getEmptyMessageKey() {
        return "message.etherloom.omni_lantern.empty";
    }

    @Override
    protected String getNoFuelTooltipKey() {
        return "tooltip.etherloom.omni_lantern.no_fuel";
    }
}
