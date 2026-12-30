package fpv;

/** A small quadcopter. x is east, y north, z up; one unit is one tile. The body looks along its own y. */
final class Drone {
    /** What the sticks say, each from -1 to 1. */
    record Sticks(float throttle, float yaw, float pitch, float roll) {}

    private static final double GRAVITY = 9.8, DRAG = 0.55, LIFT = 2.6 * GRAVITY, CLIMB = 6, RATE = Math.toRadians(300), TURN = Math.toRadians(150), LEAN = Math.toRadians(42), FLOOR = 0.25, STEP = 1 / 240.0;

    double x, y, z, vx, vy, vz;
    /** The body's turn as a quaternion, and how fast it turns about its own axes. */
    double qx, qy, qz, qw = 1;
    private double rx, ry, rz, heading, pitch, roll, throttle = 1 / 2.6;

    Drone(double x, double y, double z, double heading) { this.x = x; this.y = y; this.z = z; this.heading = heading; turn(heading, 0, 0); }

    double speed() { return Math.sqrt(vx * vx + vy * vy + vz * vz); }

    void fly(double seconds, Sticks s, boolean easy) {
        for (double left = Math.min(seconds, 0.1); left > 0; left -= STEP) step(Math.min(left, STEP), s, easy);
    }

    private void step(double t, Sticks s, boolean easy) {
        double push;
        if (easy) {
            double soft = Math.min(1, t * 6);
            heading -= s.yaw * TURN * t;
            pitch += (-s.pitch * LEAN - pitch) * soft;
            roll += (s.roll * LEAN - roll) * soft;
            turn(heading, pitch, roll);
            // enough to stay at this height however far it leans, and a little more or less to climb or sink
            push = (GRAVITY + (s.throttle * CLIMB - vz) * 4) / Math.max(0.5, Math.cos(pitch) * Math.cos(roll));
        } else {
            double soft = Math.min(1, t * 14);
            rx += (-s.pitch * RATE - rx) * soft;
            ry += (s.roll * RATE - ry) * soft;
            rz += (-s.yaw * TURN - rz) * soft;
            spin(rx * t, ry * t, rz * t);
            throttle = Math.clamp(throttle + s.throttle * t * 1.2, 0, 1);
            push = throttle * LIFT;
        }
        push = Math.clamp(push, 0, LIFT);
        // the body's own "up"
        double ux = 2 * (qx * qz + qw * qy), uy = 2 * (qy * qz - qw * qx), uz = 1 - 2 * (qx * qx + qy * qy);
        vx += (ux * push - vx * DRAG) * t;
        vy += (uy * push - vy * DRAG) * t;
        vz += (uz * push - GRAVITY - vz * DRAG) * t;
        x += vx * t;
        y += vy * t;
        z += vz * t;
        if (z < FLOOR) { z = FLOOR; vz = Math.abs(vz) * 0.3; vx *= 1 - Math.min(1, 3 * t); vy *= 1 - Math.min(1, 3 * t); }
    }

    /** Heading about z, then nose up or down about x, then lean about y. */
    private void turn(double heading, double pitch, double roll) {
        qx = qy = 0;
        qz = Math.sin(heading / 2);
        qw = Math.cos(heading / 2);
        times(Math.sin(pitch / 2), 0, 0, Math.cos(pitch / 2));
        times(0, Math.sin(roll / 2), 0, Math.cos(roll / 2));
    }

    private void spin(double a, double b, double c) {
        double angle = Math.sqrt(a * a + b * b + c * c);
        if (angle < 1e-9) return;
        double k = Math.sin(angle / 2) / angle;
        times(a * k, b * k, c * k, Math.cos(angle / 2));
        double n = Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        qx /= n; qy /= n; qz /= n; qw /= n;
    }

    private void times(double x, double y, double z, double w) {
        double a = qw * x + qx * w + qy * z - qz * y, b = qw * y - qx * z + qy * w + qz * x, c = qw * z + qx * y - qy * x + qz * w, d = qw * w - qx * x - qy * y - qz * z;
        qx = a; qy = b; qz = c; qw = d;
    }

    /** Hangs level below the drone: it follows the leaning only a little and looks slightly down. */
    float[] steadyCamera() {
        Drone d = new Drone(0, 0, 0, 0);
        d.turn(heading, pitch * 0.35, roll * 0.35);
        return d.camera(Math.toRadians(-14));
    }

    /** The turn of a camera that looks along the body, tilted up by {@code up}: the game's cameras look along -z, with y up. */
    float[] camera(double up) {
        double a = (Math.PI / 2 + up) / 2, s = Math.sin(a), c = Math.cos(a);
        return new float[]{(float) (qw * s + qx * c), (float) (qy * c + qz * s), (float) (qz * c - qy * s), (float) (qw * c - qx * s)};
    }
}
