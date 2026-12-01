#include <WiFi.h>
#include <PubSubClient.h>

#include <freertos/FreeRTOS.h>
#include <freertos/task.h>

// Pini
#define LED_PIN 8
#define BUTTON_PIN 9

// Wi-Fi
const char* WIFI_SSID = "wi-fi";
const char* WIFI_PASSWORD = "password";

// MQTT
const char* MQTT_SERVER = "control.aut.utcluj.ro";
const int MQTT_PORT = 11188;

const char* MQTT_TOPIC =
    "ssatr/boroica-alexandru/devices/esp32-226f70/tracker";

const char* MQTT_CONFIRM_TOPIC =
    "ssatr/boroica-alexandru/devices/esp32-226f70/tracker/confirmation";

// Clienti
WiFiClient wifiClient;
PubSubClient mqttClient(wifiClient);

// Starea sistemului
//volatile bool busNear = false;
//bool boardingConfirmed = false;

volatile bool busNear = false;
volatile bool boardingConfirmed = false;
volatile bool confirmationPending = false;

// Task-uri FreeRTOS
TaskHandle_t buttonTaskHandle = nullptr;

TaskHandle_t mqttTaskHandle = nullptr;

// INTRERUPERE BUTON

void IRAM_ATTR buttonISR() {
    BaseType_t higherPriorityTaskWoken = pdFALSE;

    if (buttonTaskHandle != nullptr) {
        vTaskNotifyGiveFromISR(
            buttonTaskHandle,
            &higherPriorityTaskWoken
        );
    }

    if (higherPriorityTaskWoken == pdTRUE) {
        portYIELD_FROM_ISR();
    }
}

// CALLBACK MQTT

void mqttCallback(char* topic, byte* payload, unsigned int length) {

    String message;

    for (unsigned int i = 0; i < length; i++) {
        message += (char)payload[i];
    }

    if (String(topic) == MQTT_TOPIC) {

      //  busNear = message.indexOf("\"near\":true") >= 0;

      //  digitalWrite(LED_PIN, busNear ? LOW : HIGH);

      busNear = message.indexOf("\"near\":true") >= 0;

      if (!boardingConfirmed) {
        digitalWrite(LED_PIN, busNear ? LOW : HIGH);
}

        Serial.println(message);

        if (busNear) {
            Serial.println("AUTOBUZ IN APROPIERE!");
        }
    }
}

// WI-FI

void connectWiFi() {

    Serial.print("Conectare Wi-Fi");

    WiFi.begin(WIFI_SSID, WIFI_PASSWORD);

    while (WiFi.status() != WL_CONNECTED) {
        delay(500);
        Serial.print(".");
    }

    Serial.println("\nWi-Fi conectat!");
    Serial.println(WiFi.localIP());
}

// MQTT

void reconnectMQTT() {

    while (!mqttClient.connected()) {

        Serial.print("Conectare MQTT...");

        if (mqttClient.connect("esp32-226f70")) {

            Serial.println("conectat!");

            mqttClient.subscribe(MQTT_TOPIC);

            Serial.println("Abonat la topicul tracker.");

        } else {

            Serial.print("Eroare MQTT: ");
            Serial.println(mqttClient.state());

            delay(3000);
        }
    }
}

// TASK 1 - COMUNICARE MQTT

void mqttTask(void* parameter) {

    for (;;) {

        if (!mqttClient.connected()) {
            reconnectMQTT();
        }

        mqttClient.loop();

        // Verificam daca exista o confirmare de transmis
        if (confirmationPending && mqttClient.connected()) {

            if (mqttClient.publish(
                MQTT_CONFIRM_TOPIC,
                "{\"boarded\":true}"
            )) {
                confirmationPending = false;
                Serial.println("Confirmare transmisa prin MQTT.");
            }
        }

        vTaskDelay(pdMS_TO_TICKS(10));
    }
}

// TASK 2 - BUTON BOOT

void buttonTask(void* parameter) {

    for (;;) {

        ulTaskNotifyTake(pdTRUE, portMAX_DELAY);

        // Debounce
        vTaskDelay(pdMS_TO_TICKS(200));

        if (!boardingConfirmed) {

            if (busNear) {

                boardingConfirmed = true;

                digitalWrite(LED_PIN, HIGH);

                confirmationPending = true;

                Serial.println("URCARE CONFIRMATA!");

            } else {

                Serial.println(
                    "Autobuzul nu este inca in apropiere."
                );
            }

        } else {

            boardingConfirmed = false;

            digitalWrite(LED_PIN, busNear ? LOW : HIGH);

            Serial.println("TRACKING REACTIVAT!");
        }
    }
}

// SETUP

void setup() {

    Serial.begin(115200);

    pinMode(LED_PIN, OUTPUT);
    digitalWrite(LED_PIN, HIGH);

    pinMode(BUTTON_PIN, INPUT_PULLUP);

    // Conectarea Wi-Fi originala
    connectWiFi();

    mqttClient.setServer(MQTT_SERVER, MQTT_PORT);
    mqttClient.setCallback(mqttCallback);

    // Cream task-ul butonului
    xTaskCreate(
        buttonTask,
        "ButtonTask",
        4096,
        nullptr,
        2,
        &buttonTaskHandle
    );

    // Activam intreruperea dupa crearea task-ului
    attachInterrupt(
        digitalPinToInterrupt(BUTTON_PIN),
        buttonISR,
        FALLING
    );

    // Cream task-ul MQTT
    xTaskCreate(
        mqttTask,
        "MQTTTask",
        6144,
        nullptr,
        1,
        &mqttTaskHandle
    );

    Serial.println("Task-urile FreeRTOS au fost pornite.");
}

void loop() {
    vTaskDelay(pdMS_TO_TICKS(1000));
}
