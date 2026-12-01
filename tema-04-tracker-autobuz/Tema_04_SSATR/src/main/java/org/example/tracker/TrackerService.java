
package org.example.tracker;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class TrackerService {

    private static final double EARTH_RADIUS_METERS = 6371000.0;
    //private static final long VEHICLE_TIMEOUT_MS = 60_000;
    private static final long VEHICLE_TIMEOUT_MS = 45_000;

    private final String selectedLine;
    private final String selectedTripId;
    private final double stopLatitude;
    private final double stopLongitude;
    private final double proximityThreshold;
    private final MqttPublisher mqttPublisher;

    // Evidenta vehiculelor urmarite, dupa ID.
    private final Map<String, VehiclePosition> vehicles = new HashMap<>();

    private static class VehiclePosition {
        double distance;
        long lastUpdate;

        VehiclePosition(double distance, long lastUpdate) {
            this.distance = distance;
            this.lastUpdate = lastUpdate;
        }
    }

    public TrackerService(
            String selectedLine,
            String selectedTripId,
            double stopLatitude,
            double stopLongitude,
            double proximityThreshold,
            MqttPublisher mqttPublisher
    ) {
        this.selectedLine = selectedLine;
        this.selectedTripId = selectedTripId;
        this.stopLatitude = stopLatitude;
        this.stopLongitude = stopLongitude;
        this.proximityThreshold = proximityThreshold;
        this.mqttPublisher = mqttPublisher;
    }

    public double calculateDistance(double latitude, double longitude) {
        double lat1 = Math.toRadians(stopLatitude);
        double lat2 = Math.toRadians(latitude);
        double deltaLat = Math.toRadians(latitude - stopLatitude);
        double deltaLon = Math.toRadians(longitude - stopLongitude);

        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(lat1) * Math.cos(lat2)
                * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

        return EARTH_RADIUS_METERS * c;
    }

    public synchronized void processVehicle(Vehicle vehicle) {

        long now = System.currentTimeMillis();

        // 1. Eliminam vehiculele pentru care nu mai avem actualizari.
        boolean removed = false;

        Iterator<Map.Entry<String, VehiclePosition>> iterator =
                vehicles.entrySet().iterator();

        while (iterator.hasNext()) {
            Map.Entry<String, VehiclePosition> entry = iterator.next();

            if (now - entry.getValue().lastUpdate > VEHICLE_TIMEOUT_MS) {
                iterator.remove();
                removed = true;
            }
        }

        // 2. Verificam daca vehiculul primit corespunde selectiei.
        boolean matchesSelection =
                selectedLine.equals(vehicle.line)
                        && (vehicle.tripId == null
                        || vehicle.tripId.equals(selectedTripId));

        if (vehicle.id != null) {

            if (matchesSelection) {

                // 3. Actualizam pozitia vehiculului dupa ID.
                double distance = calculateDistance(
                        vehicle.latitude,
                        vehicle.longitude
                );

                vehicles.put(
                        vehicle.id,
                        new VehiclePosition(distance, now)
                );

                System.out.printf(
                        "Autobuz ID %s - distanta fata de statie: %.1f metri%n",
                        vehicle.id,
                        distance
                );

            } else {
                // Daca vehiculul nu mai corespunde selectiei,
                // eliminam eventuala pozitie memorata anterior.
                if (vehicles.remove(vehicle.id) != null) {
                    removed = true;
                }
            }
        }

        // 4. Determinam cea mai mica distanta dintre vehiculele urmarite.
        double nearestDistance = vehicles.values()
                .stream()
                .mapToDouble(position -> position.distance)
                .min()
                .orElse(-1.0);

        boolean busNear =
                nearestDistance >= 0
                        && nearestDistance <= proximityThreshold;

        // 5. Publicam starea generala catre ESP32.
        // Publicam la fiecare actualizare relevanta sau cand
        // eliminarea unui vehicul schimba datele urmarite.
        if (matchesSelection || removed) {

            mqttPublisher.publishTrackerState(
                    busNear,
                    nearestDistance
            );

            if (busNear) {
                System.out.printf(
                        "ATENTIE: Cel mai apropiat autobuz este la %.1f metri!%n",
                        nearestDistance
                );
            }
        }
    }
}
