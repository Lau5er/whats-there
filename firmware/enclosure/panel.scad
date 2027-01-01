// Wall case for the pantry panel (ESP32-P4-Function-EV-Board with its 7" display), without screws: the frame
// clicks into the shell and presses the glass against the long standoffs, whose ends stand in rings on the back.
// Seen from the front in landscape: x to the right, y up, z towards you. Hung in portrait, x = 0 (left) is the top.
// openscad -D 'part="frame"' -o frame.stl panel.scad   (likewise "shell" and "lid"; they lie as they are printed, no supports)
part = "both"; // frame, shell, lid, both, cut and cut_scanner (assembled and cut open, to look at)
scanner = true; // a place for the GM67 barcode scanner at the lower end, closed by the lid

// Front of the glass to the far end of the long standoffs is about 34.5 mm. A little more room than that: thin foam
// behind the frame takes up the rest, but a shell that is too shallow does not close.
depth = 35;
glass = [165, 100];     // measured, and as in the data sheet

// From Espressif's drawings:
holes = [145, 80];      // distances of the four outer holes
usb_x = [78, 123];      // where the three USB-C sockets are, along the upper long edge
usb_z = [5, 27];        // and how far from the back: their middle is at about 18

wall = 2.4;
back = 2.4;
face = 2;               // thickness of the frame
cover = 2.5;            // how far it covers the glass; the picture starts 3.9 from the edge
gap = 0.5;              // glass to clips
clip = [14, 1.6, 12];   // width, thickness, length
catch = 0.8;            // how far the clips hook into the wall
loose = 0.25;           // between the two parts
$fn = 48;

// GM67, from its manual: the board is 27.5 x 46.5, the head 28 wide, 14 high in all. It looks down and to the front,
// so that a package is read some centimetres away from the wall.
module_size = [46.5, 28, 14];
spare = 1;              // around it, also for the adhesive tape that holds it
tilt = 25;
plug = 7;               // behind it, for its cable

room = gap + clip.y + loose;    // around the glass, also for the display's folded cables
inner = [glass.x + 2*room, glass.y + 2*room];
outer = [inner.x + 2*wall, inner.y + 2*wall];
height = back + depth;
chin = [plug + cos(tilt)*(module_size.x + 0.5) + wall, module_size.y + spare + 2*room + 2*wall]; // the scanner's part, outside
chin_clips = [13, 36];

module plate(size, r, h) linear_extrude(h) offset(r) square([size.x - 2*r, size.y - 2*r], center = true);

// Each child points outwards along +y, from the edge of the glass. Near the corners and on the short sides only:
// the display's cables come round one of the long sides.
module at_clips() {
    for (x = [-68, 68], s = [0, 180]) rotate(s) translate([x, glass.y/2, 0]) children();
    for (s = [90, 270], x = [-20, 20]) rotate(s) translate([x, glass.x/2, 0]) children();
}

// The hook's ridge, at z = 0, sloped on both sides: clicks in, and comes out again with some force.
module ridge(width, out) translate([-width/2, 0, 0]) rotate([90, 0, 90]) linear_extrude(width)
    polygon([[0, -1.6], [out, -0.3], [out, 0.3], [0, 1.2]]);

module frame() {        // front face at z = 0, printed like this
    difference() {
        plate(outer, 5, face);
        translate([0, 0, -1]) plate([glass.x - 2*cover, glass.y - 2*cover], 2, face + 2);
        // softer edge around the picture
        hull() {
            translate([0, 0, -0.01]) plate([glass.x - 2*cover + 2, glass.y - 2*cover + 2], 2.5, 0.01);
            translate([0, 0, 1]) plate([glass.x - 2*cover, glass.y - 2*cover], 2, 0.01);
        }
    }
    at_clips() {
        translate([-clip.x/2, gap, face - 0.01]) cube([clip.x, clip.y, clip.z]);
        translate([0, gap + clip.y, face + clip.z - 3]) ridge(clip.x, catch + loose);
    }
}

// From here on for the scanner. Its rear lower edge, x pointing along it:
module at_scanner() translate([outer.x/2 + plug, 0, back]) rotate([0, -tilt, 0]) children();
module scanner_body(more = 0) at_scanner() translate([0, -(module_size.y + more)/2, 0]) cube(module_size + [0, more, more]);
// What it sees and lights, 45 degrees wide, from a face a little smaller than its own: the rest holds it back.
module beam() at_scanner() hull() {
    translate([module_size.x - 0.5, -12.8, 1.2]) cube([0.01, 25.6, module_size.z - 1.2]);
    translate([module_size.x + 29.5, -25.3, -11.3]) cube([0.01, 50.6, module_size.z + 23.8]);
}
module at_chin_clips() for (x = chin_clips, s = [-1, 1]) translate([outer.x/2 + x, s*(chin.y/2 - wall - room), 0]) rotate(s > 0 ? 0 : 180) children();

module chin_plate(h, r = 4) translate([outer.x/2 - 6, -chin.y/2, 0]) linear_extrude(h) {
    square([chin.x + 6 - r, chin.y]);
    translate([chin.x + 6 - 2*r, r]) offset(r) square([r, chin.y - 2*r]);
}

module scanner_part() difference() {
    intersection() { chin_plate(height); translate([outer.x/2 - 0.01, -100, 0]) cube([200, 200, 100]); }
    // the scanner and everything in front of it; what stays below is the ramp it is stuck on
    hull() { scanner_body(spare); translate([0, 0, 40]) scanner_body(spare); }
    // behind it, for the cable
    translate([outer.x/2 - 1, -(module_size.y + spare)/2, back]) cube([plug + 1.5, module_size.y + spare, height]);
    // beside it, for the lid's clips
    translate([outer.x/2 + 4, -(chin.y/2 - wall), height - clip.z - 1]) cube([chin.x - 4 - wall, chin.y - 2*wall, height]);
    translate([0, 0, height]) mirror([0, 0, 1]) at_chin_clips() translate([0, room, clip.z - 3]) ridge(11, catch + loose + 0.2);
    beam();
}

module lid() difference() { // front face at z = 0, printed like this
    union() {
        intersection() { chin_plate(face); translate([outer.x/2 + 0.3, -100, -1]) cube([200, 200, 100]); }
        at_chin_clips() {
            translate([-5, gap, face - 0.01]) cube([10, clip.y, clip.z]);
            translate([0, gap + clip.y, face + clip.z - 3]) ridge(10, catch + loose);
        }
    }
    translate([0, 0, height + face]) mirror([0, 0, 1]) beam();
}

// For a wall screw with a head up to 8.5 mm, if the case is not glued on; slides towards x = 0 (up, in portrait).
module keyhole() {
    translate([0, 0, -1]) cylinder(d = 9.5, h = 9);
    hull() for (x = [0, -9]) translate([x, 0, -1]) cylinder(d = 4.6, h = 9);
}

module shell() {
    if (scanner) scanner_part();
    difference() {
        plate(outer, 5, height);
        if (scanner) translate([inner.x/2 - 1, -14, back]) cube([20, 28, 16]); // for its cable
        translate([0, 0, back]) plate(inner, 2.6, height);
        at_clips() translate([0, room, height - clip.z + 3]) mirror([0, 0, 1]) ridge(clip.x + 1, catch + loose + 0.2);
        for (y = [-25, 25]) translate([-outer.x/2 + 32, y, 0]) keyhole();
        // opening for the cable
        translate([usb_x[0] - glass.x/2, inner.y/2 - 1, back + usb_z[0]]) cube([usb_x[1] - usb_x[0], 20, usb_z[1] - usb_z[0]]);
        // air: in at the bottom, out at the top (in portrait)
        for (x = [-1, 1], y = [-32 : 8 : 32]) if (!scanner || x < 0 || abs(y) > 20) translate([x*outer.x/2, y, back + 10]) cube([20, 3, 12], center = true);
        for (x = [-10 : 9 : 62], y = [-14, 14]) translate([x, y, 0]) cube([3, 20, 20], center = true);
        // to lift the frame off with a screwdriver, at the bottom
        translate([outer.x/2, scanner ? 36 : 0, height]) cube([2.4, 12, 2.4], center = true);
    }
    // where the long standoffs end
    for (x = [-1, 1], y = [-1, 1]) translate([x*holes.x/2, y*holes.y/2, back - 0.01]) difference() {
        cylinder(d = 10.5, h = 3);
        translate([0, 0, -1]) cylinder(d = 7.2, h = 5);
    }
}

module assembled() {
    color("SteelBlue") shell();
    color("Orange") translate([0, 0, height + face]) mirror([0, 0, 1]) frame();
    if (scanner) color("Gold") translate([0, 0, height + face]) mirror([0, 0, 1]) lid();
}

if (part == "frame") frame();
if (part == "shell") shell();
if (part == "lid") lid();
if (part == "cut_scanner") difference() {
    union() { assembled(); color("DimGray") scanner_body(); }
    translate([-200, -200, -1]) cube([400, 200, 100]);
}
if (part == "both") { shell(); translate([0, 130, 0]) frame(); }
if (part == "cut") difference() {
    union() { assembled(); color("DimGray") translate([0, 0, height - 5.5]) plate(glass, 1, 5.5); }
    translate([-68, -200, -1]) cube([400, 400, 100]);
}
// Must both be empty.
if (part == "clash") intersection() { shell(); translate([0, 0, height + face]) mirror([0, 0, 1]) frame(); }
if (part == "clash_glass") intersection() { translate([0, 0, height - depth + 21]) plate(glass, 1, depth - 21 - 0.01); translate([0, 0, height + face]) mirror([0, 0, 1]) frame(); }
if (part == "clash_lid") intersection() { union() { shell(); scanner_body(); translate([0, 0, height + face]) mirror([0, 0, 1]) frame(); } translate([0, 0, height + face]) mirror([0, 0, 1]) lid(); }
if (part == "clash_scanner") intersection() { shell(); scanner_body(); }
