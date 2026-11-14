package dev.vibecoder.debugport;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class BillingManagerTest {

    @Test
    public void testBillingProductIds() {
        assertEquals("tip_coffee_small", BillingManager.PRODUCT_COFFEE_SMALL);
        assertEquals("tip_coffee_medium", BillingManager.PRODUCT_COFFEE_MEDIUM);
        assertEquals("tip_coffee_large", BillingManager.PRODUCT_COFFEE_LARGE);
    }
}
