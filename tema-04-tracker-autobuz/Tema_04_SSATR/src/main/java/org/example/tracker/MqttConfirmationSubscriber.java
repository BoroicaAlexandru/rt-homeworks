package org.example.tracker;

import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;

public class MqttConfirmationSubscriber {

    private final String broker =
            "tcp://control.aut.utcluj.ro:11188";

    private final String topic;

    private MqttClient client;

    public MqttConfirmationSubscriber(String topic) {
        this.topic = topic;
    }

    public void connect() throws MqttException {

        String clientId =
                "java-confirmation-" + System.currentTimeMillis();

        client = new MqttClient(
                broker,
                clientId,
                new MemoryPersistence()
        );

        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);

        client.setCallback(new MqttCallback() {

            @Override
            public void connectionLost(Throwable cause) {
                System.out.println("Conexiune MQTT pierduta.");
            }

            @Override
            public void messageArrived(
                    String receivedTopic,
                    MqttMessage message
            ) {
                String payload = new String(
                        message.getPayload(),
                        StandardCharsets.UTF_8
                );

                System.out.println(
                        "Confirmare primita de la ESP32: " + payload
                );

                if (payload.contains("\"boarded\":true")) {
                    System.out.println("URCAREA A FOST CONFIRMATA!");
                }
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {
            }
        });

        client.connect(options);
        client.subscribe(topic);

        System.out.println(
                "Abonat la topicul de confirmare: " + topic
        );
    }

    public void close() throws MqttException {
        if (client != null && client.isConnected()) {
            client.disconnect();
            client.close();
        }
    }
}
