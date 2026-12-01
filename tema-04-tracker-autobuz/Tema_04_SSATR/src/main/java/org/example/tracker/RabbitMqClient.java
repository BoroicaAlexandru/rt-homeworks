
package org.example.tracker;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

public class RabbitMqClient {

    private static final String EXCHANGE_NAME = "cluj.vehicles";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private Connection connection;
    private Channel channel;

    public void startConsuming(
            String host,
            int port,
            String username,
            String password,
            Consumer<Vehicle> vehicleHandler
    ) throws IOException, TimeoutException {

        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(host);
        factory.setPort(port);
        factory.setUsername(username);
        factory.setPassword(password);

        connection = factory.newConnection();
        channel = connection.createChannel();

        channel.exchangeDeclare(
                EXCHANGE_NAME,
                BuiltinExchangeType.FANOUT,
                false
        );

        String queueName = channel.queueDeclare().getQueue();

        channel.queueBind(queueName, EXCHANGE_NAME, "");

        System.out.println("Conectat la RabbitMQ.");
        System.out.println("Coada proprie: " + queueName);
        System.out.println("Se asteapta mesajele despre vehicule...");

        DeliverCallback deliverCallback = (consumerTag, delivery) -> {
            try {
                String message = new String(
                        delivery.getBody(),
                        StandardCharsets.UTF_8
                );

                Vehicle vehicle = objectMapper.readValue(
                        message,
                        Vehicle.class
                );

                /*
                System.out.println(
                        "Mesaj primit: linia " + vehicle.line
                                + " | ID: " + vehicle.id
                                + " | Trip ID: " + vehicle.tripId
                                + " | Destinatie: " + vehicle.headsign
                                + " | Pozitie: " + vehicle.latitude
                                + ", " + vehicle.longitude
                );

                 */

                vehicleHandler.accept(vehicle);

            } catch (Exception e) {
                System.err.println("Eroare la procesarea mesajului RabbitMQ:");
                e.printStackTrace();
            }
        };

        CancelCallback cancelCallback = consumerTag ->
                System.out.println("Consumatorul a fost oprit.");

        channel.basicConsume(
                queueName,
                true,
                deliverCallback,
                cancelCallback
        );
    }

    public void close() throws IOException, TimeoutException {
        if (channel != null && channel.isOpen()) {
            channel.close();
        }

        if (connection != null && connection.isOpen()) {
            connection.close();
        }
    }
}
