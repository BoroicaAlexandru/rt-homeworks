#include "config.h"
#include "connection.h"

#include <freertos/FreeRTOS.h>
#include <freertos/task.h>
#include <freertos/queue.h>
#include <freertos/semphr.h>

enum Phase { CAR_GREEN, CAR_YELLOW, ALL_RED, PED_GREEN };

const char* const PHASE_NAMES[] = {
    "CAR_GREEN", "CAR_YELLOW", "ALL_RED", "PED_GREEN"
};

enum Light { RED, YELLOW, GREEN };

const char* const LIGHT_NAMES[] = {
    "RED", "YELLOW", "GREEN"
};

// TODO 0: STAREA PARTAJATĂ A SEMAFORULUI

struct SemaphoreState {
    Phase phase;
    uint32_t phase_start_ms;
    bool pedestrian_request;
};

SemaphoreState semaphore_state;

SemaphoreHandle_t state_mutex = NULL;
QueueHandle_t button_queue = NULL;

// Evenimentul transmis prin coada butonului.
// Momentul sosirii este înregistrat când evenimentul intră în coadă.
struct ButtonPress {
    TickType_t arrival_tick;
};

// DECLARAREA TASKURILOR ȘI A ISR-ULUI

void control_task(void* parameter);
void output_task(void* parameter);
void button_task(void* parameter);
void IRAM_ATTR button_isr(void);

// TODO 1: TASK PERIODIC DE CONTROL

void control_task(void* parameter) {
    TickType_t last_wake_time = xTaskGetTickCount();
    const TickType_t period = pdMS_TO_TICKS(CONTROL_PERIOD_MS);

    for (;;) {
        xTaskDelayUntil(&last_wake_time, period);

        uint32_t now = millis();
        bool phase_changed = false;
        Phase new_phase = CAR_GREEN;

        if (xSemaphoreTake(state_mutex, portMAX_DELAY) == pdTRUE) {

            uint32_t elapsed = now - semaphore_state.phase_start_ms;

            switch (semaphore_state.phase) {

                case CAR_GREEN:
                    if (semaphore_state.pedestrian_request &&
                        elapsed >= CAR_GREEN_MIN_MS) {

                        semaphore_state.phase = CAR_YELLOW;
                        phase_changed = true;
                    }
                    break;

                case CAR_YELLOW:
                    if (elapsed >= CAR_YELLOW_MS) {
                        semaphore_state.phase = ALL_RED;
                        phase_changed = true;
                    }
                    break;

                case ALL_RED:
                    if (elapsed >= ALL_RED_MS) {
                        semaphore_state.phase = PED_GREEN;

                        semaphore_state.pedestrian_request = false;

                        phase_changed = true;
                    }
                    break;

                case PED_GREEN:
                    if (elapsed >= PED_GREEN_MS) {
                        semaphore_state.phase = CAR_GREEN;
                        phase_changed = true;
                    }
                    break;
            }

            if (phase_changed) {
                semaphore_state.phase_start_ms = now;
                new_phase = semaphore_state.phase;
            }

            xSemaphoreGive(state_mutex);
        }

        if (phase_changed) {
            Serial.printf("[control] Faza noua: %s\n",
                          PHASE_NAMES[new_phase]);
        }
    }
}

// TODO 2: TASK PERIODIC DE IEȘIRE

void output_task(void* parameter) {
    TickType_t last_wake_time = xTaskGetTickCount();
    const TickType_t period = pdMS_TO_TICKS(OUTPUT_PERIOD_MS);

    for (;;) {
        xTaskDelayUntil(&last_wake_time, period);

        SemaphoreState local_state;

        if (xSemaphoreTake(state_mutex, portMAX_DELAY) == pdTRUE) {
            local_state = semaphore_state;
            xSemaphoreGive(state_mutex);
        } else {
            continue;
        }

        Light cars = RED;
        Light pedestrians = RED;

        bool waiting = local_state.pedestrian_request;
        uint32_t remaining_seconds = 0;

        switch (local_state.phase) {

            case CAR_GREEN:
                cars = GREEN;
                pedestrians = RED;
                break;

            case CAR_YELLOW:
                cars = YELLOW;
                pedestrians = RED;
                break;

            case ALL_RED:
                cars = RED;
                pedestrians = RED;
                break;

            case PED_GREEN:
                cars = RED;
                pedestrians = GREEN;

                {
                    uint32_t elapsed =
                        millis() - local_state.phase_start_ms;

                    if (elapsed < PED_GREEN_MS) {
                        uint32_t remaining_ms =
                            PED_GREEN_MS - elapsed;

                        remaining_seconds =
                            (remaining_ms + 999) / 1000;
                    }
                }
                break;
        }

        waiting = local_state.pedestrian_request;

        digitalWrite(LED_PIN, waiting ? LOW : HIGH);

        char payload[192];

        snprintf(
            payload,
            sizeof(payload),
            "%s;%llu;%s;%s;%s;%d;%lu",
            DEVICE_ID,
            (unsigned long long)epoch_ms(),
            PHASE_NAMES[local_state.phase],
            LIGHT_NAMES[cars],
            LIGHT_NAMES[pedestrians],
            waiting ? 1 : 0,
            (unsigned long)remaining_seconds
        );

        mqtt_publish("lights", payload);
    }
}

// TODO 3: TASK SPORADIC PENTRU APĂSĂRILE BUTONULUI

void button_task(void* parameter) {
    ButtonPress press;

    bool has_last_accepted = false;
    TickType_t last_accepted_tick = 0;

    const TickType_t min_interval =
        pdMS_TO_TICKS(MIN_INTERARRIVAL_MS);

    for (;;) {

        if (xQueueReceive(button_queue, &press, portMAX_DELAY) == pdTRUE) {

            if (has_last_accepted &&
                (TickType_t)(press.arrival_tick - last_accepted_tick)
                    < min_interval) {

                Serial.println("[button] Apasare respinsa: prea apropiata");
                continue;
            }

            if (xSemaphoreTake(state_mutex, portMAX_DELAY) == pdTRUE) {

                semaphore_state.pedestrian_request = true;

                xSemaphoreGive(state_mutex);

                last_accepted_tick = press.arrival_tick;
                has_last_accepted = true;

                Serial.println("[button] Cerere pieton acceptata");
            }
        }
    }
}

// TODO 3: ISR PENTRU BUTONUL BOOT

void IRAM_ATTR button_isr(void) {
    ButtonPress press;
    press.arrival_tick = xTaskGetTickCountFromISR();

    BaseType_t higher_priority_task_woken = pdFALSE;

    xQueueSendFromISR(
        button_queue,
        &press,
        &higher_priority_task_woken
    );

    if (higher_priority_task_woken == pdTRUE) {
        portYIELD_FROM_ISR();
    }
}

// COMENZI MQTT

void command_received(const char* text) {
    //Serial.printf("[mqtt] comanda primita: %s\n", text);
Serial.printf("[mqtt] comanda primita: [%s], lungime: %d\n", text, strlen(text));
    // Doar comanda BUTTON este acceptată.
    if (strcmp(text, "BUTTON") == 0) {

        ButtonPress press;
        press.arrival_tick = xTaskGetTickCount();

        // Timeout 0: callback-ul MQTT nu așteaptă eliberarea cozii.
        if (xQueueSend(button_queue, &press, 0) != pdTRUE) {
            Serial.println("[mqtt] Coada butonului este plina");
        }
    }
}

// SETUP

void setup() {
    Serial.begin(115200);

    // Nu blocăm taskurile dacă Serial Monitor nu este deschis.
    Serial.setTxTimeoutMs(0);

    uint32_t t = millis();

    while (!Serial && millis() - t < 3000) {
        delay(10);
    }

    delay(200);

    Serial.println();

    Serial.printf(
        "=== tema 03: STUDENT %s, DEVICE_ID %s ===\n",
        STUDENT,
        DEVICE_ID
    );

    pinMode(LED_PIN, OUTPUT);
    digitalWrite(LED_PIN, HIGH);  // LED stins

    pinMode(BUTTON_PIN, INPUT_PULLUP);

    wifi_connect();
    time_sync();

    // TODO 0 (a): CREAREA MUTEXULUI ȘI A COZII

    state_mutex = xSemaphoreCreateMutex();

    button_queue = xQueueCreate(
        10,
        sizeof(ButtonPress)
    );

    if (state_mutex == NULL || button_queue == NULL) {
        Serial.println("[error] Nu s-au putut crea mutexul sau coada");

        while (true) {
            delay(1000);
        }
    }

    // Starea inițială a semaforului.
    semaphore_state.phase = CAR_GREEN;
    semaphore_state.phase_start_ms = millis();
    semaphore_state.pedestrian_request = false;

    mqtt_start();

    // TODO 0 (b): CREAREA CELOR TREI TASKURI

    // Control: perioadă 100 ms, prioritate mai mare.
    xTaskCreate(
        control_task,
        "ControlTask",
        4096,
        NULL,
        4,
        NULL
    );

    // Ieșire: perioadă 500 ms, prioritate mai mică.
    xTaskCreate(
        output_task,
        "OutputTask",
        4096,
        NULL,
        2,
        NULL
    );

    // Task sporadic pentru apăsările butonului.
    xTaskCreate(
        button_task,
        "ButtonTask",
        4096,
        NULL,
        3,
        NULL
    );

    // Înregistrarea întreruperii butonului BOOT.
    attachInterrupt(
        digitalPinToInterrupt(BUTTON_PIN),
        button_isr,
        FALLING
    );

    Serial.println("[setup] Semaforul a fost initializat");
}

void loop() {
    delay(1000);
}
