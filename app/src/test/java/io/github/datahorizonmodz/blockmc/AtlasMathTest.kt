package io.github.datahorizonmodz.blockmc

import org.junit.Assert.*
import org.junit.Test

class AtlasMathTest {
    @Test fun negativeCoordsAndBounds(){assertEquals(-1,blockToChunk(-1));assertEquals(15,blockInChunk(-1));assertEquals(-1,blockToChunk(-16));assertEquals(0,blockInChunk(-16));assertNull(jumpPoint("30000001","0"));assertEquals(JumpPoint(-20,19),jumpPoint(" -20","19"))}
    @Test fun zoomRetainsBlockUnderFinger(){val base=50.0;val next=zoomAnchor(base,150f,100f,0f,2f,8f);assertEquals(75.0,next+(150f-100f)/8f,0.00001)}
}
