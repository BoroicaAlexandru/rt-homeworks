
package org.example.tracker;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Scanner;

public class Main {

    public static void main(String[] args) {

        Scanner scanner = new Scanner(System.in);

        try {
            // Conectarea la API-ul CTP
            CtpApiClient client = new CtpApiClient(AppConfig.API_KEY);

            JsonNode linesData = client.getLines();
            JsonNode routes = linesData.path("lines");

            System.out.println("=== LINII CTP DISPONIBILE ===");

            // Verificarea listei de linii
            if (!routes.isArray() || routes.isEmpty()) {
                System.out.println("Nu am putut identifica lista de linii.");
                System.out.println("Raspunsul API:");
                System.out.println(linesData.toPrettyString());
                return;
            }

            for (JsonNode route : routes) {
                System.out.println(
                        "ID: " + route.path("route_id").asInt()
                                + " | Linia: " + route.path("line").asText()
                                + " | " + route.path("name").asText()
                );
            }

            // Selectarea liniei
            System.out.print("\nIntrodu ID-ul liniei dorite: ");
            int routeId = Integer.parseInt(scanner.nextLine());

            JsonNode lineDetails = client.getLineDetails(routeId);
            JsonNode directions = lineDetails.path("directions");

            // Afisarea directiilor
            System.out.println("\n=== DIRECTII DISPONIBILE ===");

            for (int i = 0; i < directions.size(); i++) {
                System.out.println(
                        i + " - " +
                                directions.get(i).path("headsign").asText()
                );
            }

            System.out.print("\nSelecteaza directia: ");
            int directionIndex = Integer.parseInt(scanner.nextLine());

            if (directionIndex < 0 || directionIndex >= directions.size()) {
                throw new IllegalArgumentException("Directie invalida.");
            }

            JsonNode selectedDirection = directions.get(directionIndex);
            String selectedTripId = selectedDirection.path("trip_id").asText();
            JsonNode stops = selectedDirection.path("stops");

            // Afisarea statiilor
            System.out.println("\n=== STATII DISPONIBILE ===");

            for (int i = 0; i < stops.size(); i++) {
                JsonNode stop = stops.get(i);

                System.out.println(
                        i + " - " + stop.path("name").asText()
                                + " (ID: " + stop.path("id").asInt() + ")"
                );
            }

            System.out.print("\nSelecteaza statia: ");
            int stopIndex = Integer.parseInt(scanner.nextLine());

            if (stopIndex < 0 || stopIndex >= stops.size()) {
                throw new IllegalArgumentException("Statie invalida.");
            }

            JsonNode selectedStop = stops.get(stopIndex);

            String selectedLine = lineDetails.path("line").asText();
            double stopLatitude = selectedStop.path("lat").asDouble();
            double stopLongitude = selectedStop.path("lon").asDouble();

            System.out.println("\n=== SELECTIE CONFIRMATA ===");
            System.out.println("Linia: " + selectedLine);
            System.out.println("Directia: " +
                    selectedDirection.path("headsign").asText());
            System.out.println("Trip ID: " + selectedTripId);
            System.out.println("Statia: " +
                    selectedStop.path("name").asText());
            System.out.println("ID statie: " +
                    selectedStop.path("id").asInt());

            String mqttTopic =
                    "ssatr/boroica-alexandru/devices/esp32-226f70/tracker";

            MqttPublisher mqttPublisher = new MqttPublisher(mqttTopic);
            mqttPublisher.connect();

            // Abonare la confirmarile trimise de ESP32
            String confirmationTopic =
                    "ssatr/boroica-alexandru/devices/esp32-226f70/tracker/confirmation";

            MqttConfirmationSubscriber confirmationSubscriber =
                    new MqttConfirmationSubscriber(confirmationTopic);

            confirmationSubscriber.connect();

            // Initializarea serviciului de urmarire
            TrackerService trackerService = new TrackerService(
                    selectedLine,
                    selectedTripId,
                    stopLatitude,
                    stopLongitude,
                    300.0,
                    //1500,
                    mqttPublisher
            );

            System.out.println("\n=== TRACKER ACTIV ===");
            System.out.println("Se asteapta pozitiile autobuzelor...");

            // Conectarea la RabbitMQ
            RabbitMqClient rabbitMqClient = new RabbitMqClient();

            rabbitMqClient.startConsuming(
                    AppConfig.RABBIT_HOST,
                    AppConfig.RABBIT_PORT,
                    AppConfig.RABBIT_USERNAME,
                    AppConfig.RABBIT_PASSWORD,
                    trackerService::processVehicle
            );

        } catch (Exception e) {
            System.err.println("Eroare in aplicatie:");
            e.printStackTrace();
        }
    }
}
