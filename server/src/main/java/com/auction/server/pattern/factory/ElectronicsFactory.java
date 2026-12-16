package com.auction.server.pattern.factory;

import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
 
public class ElectronicsFactory extends ItemFactory {
    @Override public String type() { return "ELECTRONICS"; }
    @Override protected Item newItem() { return new Electronics(); }
}
