package com.auction.server.pattern.factory;
import java.util.HashMap;
import java.util.Map;
import com.auction.common.model.item.Item;
import java.util.UUID;
public final class ItemFactoryRegistry {
    private static final String DEFAULT_TYPE = "ELECTRONICS";
    private final Map<String, ItemFactory> factories = new HashMap<>();

    public static ItemFactoryRegistry withDefaults() {
        return new ItemFactoryRegistry()
                .register(new ElectronicsFactory())
                .register(new ArtFactory())
                .register(new VehicleFactory());
    }

    public ItemFactoryRegistry register(ItemFactory factory) {
        factories.put(factory.type(), factory);
        return this;
    }

    public ItemFactory get(String type) {
        String key = (type == null || type.isBlank()) ? DEFAULT_TYPE : type.toUpperCase();
        ItemFactory factory = factories.get(key);
        if (factory == null) throw new IllegalArgumentException("Loại sản phẩm không hỗ trợ: " + type);
        return factory;
    }
}