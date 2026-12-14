package com.auction.server.service;

import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.common.protocol.dto.ItemDTO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ItemServiceTest {
    private static final String SELLER_ID = "seller-1";

    private final InMemoryItemDao items = new InMemoryItemDao();
    private final ItemService service = new ItemService(items);

    @Test
    void createsArtAndSavesProductDetailsForSeller() {
        Item created = service.create(SELLER_ID, "art", "Oil painting", "On canvas", 100);

        assertNotNull(created.getId());
        Item saved = service.find(created.getId());
        assertInstanceOf(Art.class, saved);
        assertEquals(created.getId(), saved.getId());
        assertEquals(SELLER_ID, saved.getSellerId());
        assertEquals("Oil painting", saved.getTitle());
        assertEquals("On canvas", saved.getDescription());
        assertEquals(100, saved.getStartingPrice());
    }

    @Test
    void describesCreatedVehicleWithItsCategoryAndPrice() {
        Item created = service.create(SELLER_ID, "VEHICLE", "Motorbike", "Used", 1_500_000);

        assertInstanceOf(Vehicle.class, created);
        ItemDTO dto = ItemService.describe(created);
        assertEquals(created.getId(), dto.id);
        assertEquals("VEHICLE", dto.type);
        assertEquals("Motorbike", dto.name);
        assertEquals("Used", dto.description);
        assertEquals(1_500_000, dto.startingPrice);
        assertEquals(SELLER_ID, dto.sellerId);
    }

    @Test
    void defaultsToElectronicsAndEmptyDescriptionWhenOmitted() {
        Item created = service.create(SELLER_ID, null, "Camera", null, 100);

        assertInstanceOf(Electronics.class, created);
        assertEquals("", created.getDescription());
    }

    @Test
    void rejectsBlankNameOrNonPositivePriceWithoutSavingProduct() {
        assertThrows(IllegalArgumentException.class, () -> service.create(SELLER_ID, "ART", " ", "", 100));
        assertThrows(IllegalArgumentException.class, () -> service.create(SELLER_ID, "ART", "Painting", "", 0));
        assertThrows(IllegalArgumentException.class, () -> service.create(SELLER_ID, "ART", "Painting", "", -1));
        assertTrue(items.findAll().isEmpty());
    }
}
