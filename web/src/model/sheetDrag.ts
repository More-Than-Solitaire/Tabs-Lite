/** When dragging a sheet away closes it. */

/** The part of its size a sheet has to be dragged to close when it's let go slowly */
const CLOSE_FRACTION = 0.3;
/** How fast, in px per ms, a flick closes it however short it was */
const FLICK_SPEED = 0.5;
/** The shortest flick that counts, in px, so a tap that slips doesn't close it */
const FLICK_MIN_DISTANCE = 24;

/**
 * Whether a sheet `size` px long closes when it's let go after being dragged `distance` px away, at `speed` px per ms
 * (negative while it was being pushed back).
 */
export function dragCloses(distance: number, speed: number, size: number): boolean {
  if (speed < 0) return false;
  return distance > size * CLOSE_FRACTION || (distance > FLICK_MIN_DISTANCE && speed > FLICK_SPEED);
}
