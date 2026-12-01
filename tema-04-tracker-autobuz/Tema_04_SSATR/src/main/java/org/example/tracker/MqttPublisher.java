package org.example.tracker;

import org.eclipse.paho.client.mqttv3.*;

import java.nio.charset.StandardCharsets;

import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

public class MqttPublisher {

    private final String broker = "tcp://control.aut.utcluj.ro:11188";
    private final String topic;

    private MqttClient client;

    public MqttPublisher(String topic) {
        this.topic = topic;
    }

    public void connect() throws MqttException {

        String clientId = "java-tracker-" + System.currentTimeMillis();

        client = new MqttClient(
                broker,
                clientId,
                new MemoryPersistence()
        );

        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);

        client.connect(options);

        System.out.println("Conectat la brokerul MQTT.");
    }

    public void publishTrackerState(
            boolean near,
            double distance
    ) {

        if (client == null || !client.isConnected()) {
            return;
        }

        String payload = String.format(
                java.util.Locale.US,
                "{\"near\":%s,\"distance_m\":%.1f}",
                near,
                distance
        );

        try {
            MqttMessage message = new MqttMessage(
                    payload.getBytes(StandardCharsets.UTF_8)
            );

            message.setQos(0);
            message.setRetained(true);

            client.publish(topic, message);

            System.out.println("MQTT trimis: " + payload);

        } catch (MqttException e) {
            System.err.println("Eroare la publicarea MQTT:");
            e.printStackTrace();
        }
    }

    public void close() throws MqttException {
        if (client != null && client.isConnected()) {
            client.disconnect();
            client.close();
        }
    }
}
