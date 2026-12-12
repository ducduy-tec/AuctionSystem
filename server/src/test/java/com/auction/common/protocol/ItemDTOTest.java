package com.auction.common.protocol;

import com.auction.common.model.item.*;
import com.auction.common.protocol.dto.ItemDTO;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ItemDTOTest {
    @Test
    void roundTripReconstructsEachConcreteTypeAndItsOwnAttributes() {
        List<Item> items = List.of(
                new Electronics("1", "Radio", "Portable", 150, "7", "Sony", "X1", 12),
                new Art("2", "Landscape", "Canvas", 200, "7", "An", 2021, "Oil"),
                new Vehicle("3", "Sedan", "Used", 900, "7", "Honda", "City", 2019, 1234.5));
        for (Item original : items) {
            ItemDTO dto = ItemDTO.fromItem(original);
            Item restored = dto.toItem("8");
            assertEquals(original.getClass(), restored.getClass());
            assertEquals(original.getCategory(), restored.getCategory());
            assertEquals(original.getTitle(), restored.getTitle());
            assertEquals(original.getDescription(), restored.getDescription());
            assertEquals(original.getStartingPrice(), restored.getStartingPrice());
            assertEquals(original.getId(), restored.getId());
            assertEquals("8", restored.getSellerId());
            assertEquals(dto.attributes, ItemDTO.fromItem(restored).attributes);
        }
    }

    @Test
    void unknownCategoryAndNegativeStartingPriceAreRejected() {
        ItemDTO dto = ItemDTO.fromItem(new Art("1", "Portrait", "", 100, "7", "An", 2020, "Oil"));
        dto.type = "UNKNOWN";
        assertThrows(IllegalArgumentException.class, () -> dto.toItem("7"));
        dto.type = "ART";
        dto.startingPrice = -1;
        assertThrows(IllegalArgumentException.class, () -> dto.toItem("7"));
    }
}
