package top.skyeyefast.mchjong.legacy;

/** The oak manual and automatic tables from FurnitureMesh.table. */
final class FurnitureMesh extends FurnitureShape {
    private static final int WHITE = 0xffffffff, SHADE = 0xffb7aca0;

    FurnitureMesh(boolean automatic, boolean drawers) {
        this(automatic, drawers, true);
    }

    FurnitureMesh(boolean automatic, boolean drawers, boolean cloth) {
        float felt = (float) TableGeometry.FELT_HALF_WIDTH;
        float outer = (float) TableGeometry.OUTER_HALF_WIDTH;
        float leg = felt - .1625f;
        box("wood_oak", -felt - .0625f, .78125f, -felt - .0625f,
            felt + .0625f, .890625f, felt + .0625f, SHADE);
        box("wood_oak", -felt, .875f, -felt, felt, cloth ? .925f : .9375f, felt, WHITE, !cloth, true);
        frame("wood_oak", felt, outer, .859375f, 1, .015625f, WHITE);
        for (side = 0; side < 4; side++) {
            box("wood_oak", -felt + .03125f, .640625f, felt - .09375f,
                felt - .03125f, .84375f, felt + .03125f, WHITE);
            box("wood_oak", -felt + .03125f, .625f, felt - .109375f,
                felt - .03125f, .671875f, felt + .046875f, SHADE);
            if (drawers) {
                var drawer = TableGeometry.STICK_DRAWER;
                box("edge", (float) drawer.minX, (float) drawer.minY, (float) drawer.minZ,
                    (float) drawer.maxX, (float) drawer.maxY, (float) drawer.maxZ - .006f, WHITE);
                box("wood_oak", (float) drawer.minX + .012f, (float) drawer.minY + .012f, (float) drawer.minZ,
                    (float) drawer.maxX - .012f, (float) drawer.maxY - .012f, (float) drawer.maxZ - .003f, WHITE);
                box("brass", -.105f, .715f, (float) drawer.maxZ - .003f,
                    .105f, .76f, (float) drawer.maxZ, WHITE);
            }
            if (!automatic) box("wood_oak", -leg, .171875f, leg - .040625f,
                leg, .234375f, leg + .0375f, SHADE);
        }
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
            if (!automatic) {
                tapered("wood_oak", x * leg - .109375f, 0, z * leg - .109375f,
                    x * leg + .109375f, .796875f, z * leg + .109375f, .03125f, WHITE);
                box("wood_oak", x * leg - .1171875f, .5625f, z * leg - .1171875f,
                    x * leg + .1171875f, .609375f, z * leg + .1171875f, SHADE);
            }
        }
        if (automatic) automaticBase();
        for (side = 0; side < 4; side++) {
            if (automatic && !drawers) bevel("brass", -.11f, .707f, felt + .0315f, .11f, .758f, felt + .0475f, .004f, WHITE);
            box("brass", felt + .03125f, 1, felt + .03125f, felt + .09375f, 1.002f, felt + .09375f, WHITE);
        }
        if (cloth) {
            box("felt", -felt, .925f, -felt, felt, .9375f, felt, ClothTexture.CYAN, false, false);
            clothTop(felt);
        }
    }

    private void automaticBase() {
        bevel("steel", -.75f, .025f, -.75f, .75f, .14f, .75f, .05f, WHITE);
        tapered("steel", -.34375f, .125f, -.34375f, .34375f, .6875f, .34375f, .03125f, WHITE);
        bevel("steel", -.453125f, .640625f, -.453125f, .453125f, .8125f, .453125f, .03125f, WHITE);
        for (side = 0; side < 4; side++) {
            brace = true;
            tapered("steel", -.036f, 0, -.016f, .036f, .60f, .016f, -.012f, SHADE);
            brace = false;
        }
        box("brass", -.35f, .4375f, -.35f, .35f, .4765625f, .35f, WHITE);
        for (side = 0; side < 4; side++) {
            tapered("brass", -.11f, .735f, .78f, .11f, .78125f, .92f, .015f, WHITE);
        }
        box("edge", -.703125f, 0, -.703125f, .703125f, .03125f, .703125f, WHITE);
        for (side = 0; side < 4; side++) {
            for (int vent = 0; vent < 3; vent++) {
                float x = (vent - 1) * .125f;
                box("edge", x - .03125f, .53125f, .339f, x + .03125f, .59375f, .346f, WHITE);
            }
        }
    }
}
