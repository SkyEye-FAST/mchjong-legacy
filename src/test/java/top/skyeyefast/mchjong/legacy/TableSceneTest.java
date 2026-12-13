package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.MahjongVariant;

final class TableSceneTest {
    @Test void bothTablesFitTheMainModelsFootprintAndFeltPlane() {
        for (boolean automatic : new boolean[]{true, false}) {
            var furniture = new FurnitureMesh(automatic, !automatic);
            var cloth = furniture.surfaces.get("cloth");
            assertEquals(4, cloth.size());
            for (var corner : cloth) {
                assertEquals(21 / 16.0, Math.abs(corner.pos().x));
                assertEquals(21 / 16.0, Math.abs(corner.pos().z));
                assertEquals(15 / 16.0, corner.pos().y);
            }
            assertEquals(automatic, furniture.surfaces.containsKey("steel"));
            assertTrue(furniture.surfaces.containsKey("brass"));
            for (var surface : furniture.surfaces.values()) {
                assertEquals(0, surface.size() % 4);
                for (var vertex : surface) {
                    assertTrue(Math.abs(vertex.pos().x) <= TableGeometry.OUTER_HALF_WIDTH);
                    assertTrue(Math.abs(vertex.pos().z) <= TableGeometry.OUTER_HALF_WIDTH);
                }
            }
        }
    }

    @Test void heldFurnitureUsesBareWoodAndASeparateBoxInlay() {
        for (boolean automatic : new boolean[]{true, false}) {
            var table = new FurnitureMesh(automatic, !automatic, false);
            assertFalse(table.surfaces.containsKey("cloth"));
            assertFalse(table.surfaces.containsKey("felt"));
            assertTrue(table.surfaces.get("wood_oak").stream().anyMatch(v -> v.pos().y == TableGeometry.FELT_Y));
        }
        var box = new MahjongBoxMesh();
        assertEquals(4 * 6 * 4, box.surfaces.get("mahjong_box").size());
        for (var v : box.surfaces.get("mahjong_box")) {
            assertTrue(v.u() >= 0 && v.u() <= 1 && v.v() >= 0 && v.v() <= 1);
        }
        var plate = box.surfaces.get("plate").stream().mapToDouble(v -> v.pos().y).max().orElseThrow();
        var engraving = box.surfaces.get("green_dragon");
        assertEquals(4, engraving.size());
        assertTrue(engraving.stream().allMatch(v -> v.pos().y > plate));
    }

    @Test void regionalEngravingsKeepTheirMarginsEvenOnNarrowTiles() {
        assertSame(TileFaces.KANSAI, TileFaces.of(MahjongVariant.RIICHI));
        assertSame(TileFaces.HONG_KONG, TileFaces.of(MahjongVariant.MCR));
        assertSame(TileFaces.SICHUAN, TileFaces.of(MahjongVariant.SICHUAN));
        assertSame(TileFaces.TAIWAN, TileFaces.of(MahjongVariant.TAIWAN));
        assertEquals(new TileFaces.Crop(0, 0), TileFaces.crop(2));
        var crop = TileFaces.crop(1.375);
        assertEquals(0, crop.u());
        assertEquals(1.375, (1 - 2 * crop.v()) * 384 / 256, 1e-6);
    }

    @Test void seatedEyeFollowsPhysicalSideAndResets() {
        var camera = new SeatedCameraState(2, 2.10);
        for (int i = 0; i < 4; i++) {
            var eye = camera.eye(i);
            assertEquals(2 * Math.sin(i * Math.PI / 2), eye.x, 1e-6);
            assertEquals(2 * Math.cos(i * Math.PI / 2), eye.z, 1e-6);
            assertEquals(2.10, eye.y);
            assertEquals(180 - 90 * i, camera.yaw(i));
        }
        camera.look(380, 180);
        camera.scroll(100);
        camera.raise(-100);
        camera.pan(1, 1);
        assertEquals(85, camera.pitch());
        assertEquals(200, camera.yaw(0));
        assertEquals(1.6, camera.distance());
        assertEquals(.55, camera.eye(0).x);
        assertEquals(1.35, camera.eye(0).y);
        camera.reset(2, 2.10);
        assertEquals(0, camera.eye(0).x);
        assertEquals(2, camera.eye(0).z);
        assertEquals(Math.toDegrees(Math.atan2(2.10 - 15.0 / 16, 1.8)), camera.pitch(), 1e-5);
    }

    @Test void seatedLeanKeepsTheBottomEdgeAndPickerAlignedForEveryWind() {
        float tilt = new SeatedCameraState(2, 2.10).pitch();
        var size = TileDimensions.SMALL;
        for (int side = 0; side < 4; side++) {
            var center = TableGeometry.orient(.2, TableGeometry.FELT_Y + size.height() / 2, 1.2, side);
            var piece = new ChineseTableScene.Piece(0, side, ChineseTableScene.Area.HAND, 0, center,
                90 * side, false, false, size);
            assertSame(center, SeatedLean.center(piece, 0));
            var bottom = SeatedLean.local(center.add(0, -size.height() / 2, 0), piece, tilt);
            assertEquals(0, bottom.x, 1e-8);
            assertEquals(-size.height() / 2, bottom.y, 1e-8);
            assertEquals(0, bottom.z, 1e-8);
            var right = TableGeometry.orient(size.width() / 2, 0, 0, side);
            var edge = SeatedLean.local(SeatedLean.center(piece, tilt).add(right), piece, tilt);
            assertEquals(size.width() / 2, edge.x, 1e-8);
            assertEquals(0, edge.y, 1e-8);
            assertEquals(0, edge.z, 1e-8);
        }
    }

    @Test void tableLightKeepsTransparencyAndDifferentiatesTheThreeAxes() {
        int tint = 0x509cd4db;
        int top = TableLighting.shade(tint, 0, 1, 0);
        int front = TableLighting.shade(tint, 0, 0, 1);
        int side = TableLighting.shade(tint, 1, 0, 0);
        assertEquals(0x50, top >>> 24);
        assertEquals(0x50, side >>> 24);
        assertTrue((top & 255) > (front & 255));
        assertTrue((front & 255) > (side & 255));
        assertEquals(side, TableLighting.shade(tint, -1, 0, 0));
    }

    @Test void immersiveProjectionKeepsViewerAtNearRail() {
        var center = TableProjection.project(0, 0, 0);
        assertEquals(640, center.x());
        assertEquals(318, center.y());
        var near = TableProjection.seat(0, 0, 425, 0);
        var far = TableProjection.seat(2, 0, 425, 0);
        assertTrue(near.y() - center.y() > center.y() - far.y());
        assertTrue(TableProjection.seat(1, 0, 510, 0).x() > center.x());
        assertTrue(TableProjection.seat(3, 0, 510, 0).x() < center.x());
        assertEquals(3, TableBoard.side(0, 1, 3));
        assertEquals(2, TableBoard.side(0, 2, 4));
    }
}
