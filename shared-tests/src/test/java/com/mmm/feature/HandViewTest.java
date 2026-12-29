package com.mmm.feature;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HandViewTest {
    @Test void scaleAndGripRemainFiniteAndMirrored() {
        assertEquals(1f, HandView.scale(Double.NaN));
        assertEquals(0f, HandView.scale(-1));
        assertEquals(1.5f, HandView.scale(2));
        for (float size : new float[]{.25f,.5f,1f,1.5f}) {
            assertEquals(0f, HandView.offsetX(size, true, true));
            assertEquals(HandView.offsetX(size,true,false), -HandView.offsetX(size,false,false), 0.0001f);
        }
        assertEquals(0f, HandView.offsetY(1f), 0.0001f);
        assertEquals(0f, HandView.offsetZ(1f), 0.0001f);
    }
}
