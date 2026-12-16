package com.auction.server.pattern.factory;

import com.auction.common.model.item.Art;
import com.auction.common.model.item.Item;
public class ArtFactory extends ItemFactory {
    @Override public String type() { return "ART"; }
    @Override protected Item newItem() { return new Art(); }
}
