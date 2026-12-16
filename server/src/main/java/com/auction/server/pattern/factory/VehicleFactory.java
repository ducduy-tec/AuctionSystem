package com.auction.server.pattern.factory;

import com.auction.common.model.item.Vehicle;
import com.auction.common.model.item.Item;
public class VehicleFactory extends ItemFactory {
    @Override public String type() { return "VEHICLE"; }
    @Override protected Item newItem() { return new Vehicle(); }
}
