# Tema 04 – Personal Bus Tracker

## 1. Descrierea proiectului

Proiectul implementează un sistem de monitorizare a autobuzelor CTP Cluj, utilizând o aplicație Java și o placă ESP32-C3 Super Mini.

Utilizatorul selectează linia, direcția și stația pe care dorește să le urmărească. Aplicația Java preia pozițiile vehiculelor în timp real prin RabbitMQ, calculează distanța față de stația selectată și transmite informațiile către placa ESP32-C3 prin MQTT.

Placa semnalizează apropierea autobuzului prin intermediul unui LED, iar utilizatorul poate confirma urcarea folosind butonul BOOT.

## 2. Arhitectura sistemului

Sistemul este alcătuit din următoarele componente:

- **CTP Cluj Live API** – furnizează informații despre liniile de transport și traseele acestora.
- **RabbitMQ** – transmite pozițiile vehiculelor prin exchange-ul `cluj.vehicles`, de tip fanout.
- **Aplicația Java** – permite selectarea liniei și a stației, recepționează pozițiile vehiculelor, calculează distanțele și gestionează comunicarea cu placa.
- **Broker MQTT** – asigură schimbul de mesaje între aplicația Java și ESP32-C3.
- **ESP32-C3 Super Mini** – recepționează informațiile despre apropierea autobuzului, controlează LED-ul și transmite confirmarea urcării.

Comunicarea este realizată astfel:

1. Aplicația Java preia datele despre linii și trasee prin API-ul REST.
2. Pozițiile vehiculelor sunt recepționate dintr-o coadă proprie RabbitMQ, legată la exchange-ul `cluj.vehicles`.
3. Aplicația identifică vehiculele corespunzătoare liniei selectate și calculează distanța față de stație.
4. Rezultatul este transmis către ESP32-C3 prin MQTT.
5. Placa actualizează starea LED-ului și permite confirmarea urcării prin butonul BOOT.
6. Confirmarea este transmisă prin MQTT către aplicația Java.

## 3. Aplicația Java

Aplicația Java este organizată în pachetul `org.example.tracker`, fiecare clasă având un rol distinct.

| Clasă | Responsabilitate |
|---|---|
| `Main.java` | Gestionează interacțiunea cu utilizatorul și selectarea liniei, direcției și stației. |
| `AppConfig.java` | Conține parametrii de configurare și datele necesare conectării la servicii. |
| `CtpApiClient.java` | Realizează comunicarea cu API-ul CTP Cluj și preia informațiile despre linii și trasee. |
| `Direction.java` | Reprezintă direcțiile disponibile pentru o linie. |
| `Stop.java` | Reprezintă stațiile disponibile pe traseu. |
| `Vehicle.java` | Reprezintă informațiile recepționate despre vehicule. |
| `RabbitMqClient.java` | Gestionează conectarea la RabbitMQ și recepționarea mesajelor din exchange-ul `cluj.vehicles`. |
| `TrackerService.java` | Procesează pozițiile vehiculelor, identifică autobuzele relevante și calculează distanța față de stația selectată. |
| `MqttPublisher.java` | Publică prin MQTT informațiile despre apropierea autobuzului. |
| `MqttConfirmationSubscriber.java` | Recepționează confirmarea urcării transmisă de ESP32-C3. |

Aplicația utilizează o coadă RabbitMQ proprie, generată la conectare și legată la exchange-ul `cluj.vehicles`, astfel încât să poată primi independent mesajele despre vehicule.

Distanța dintre vehicul și stația selectată este calculată pe baza coordonatelor geografice. Aplicația identifică autobuzul relevant și transmite informația privind apropierea acestuia către placă.

## 4. ESP32-C3 și FreeRTOS

Aplicația de pe ESP32-C3 este implementată în Arduino IDE și utilizează FreeRTOS pentru organizarea activităților în taskuri independente.

Sunt utilizate următoarele taskuri:

- **mqttTask** – gestionează comunicarea MQTT, recepționează mesajele de la aplicația Java și transmite confirmările de urcare.
- **buttonTask** – gestionează apăsarea butonului BOOT, inclusiv tratarea notificării generate de întrerupere și eliminarea efectului contactului mecanic.

Conectarea la rețeaua Wi-Fi și inițializarea conexiunii MQTT sunt realizate la pornirea plăcii.

### LED

LED-ul indică apropierea autobuzului de stația selectată:

- LED aprins – autobuzul se află în zona de apropiere stabilită în aplicație.
- LED stins – autobuzul nu se află în zona respectivă sau urcarea a fost confirmată.

### Butonul BOOT

Butonul BOOT permite confirmarea urcării în autobuz.

Apăsarea butonului este detectată printr-o rutină de întrerupere. Ulterior, evenimentul este procesat de `buttonTask`.

Comportamentul implementat este următorul:

- Prima apăsare confirmă urcarea, stinge LED-ul și solicită transmiterea confirmării către aplicația Java.
- A doua apăsare reactivează monitorizarea, iar LED-ul revine la starea corespunzătoare ultimei informații recepționate.

## 5. Comunicația MQTT

Comunicarea dintre aplicația Java și ESP32-C3 utilizează brokerul MQTT al laboratorului.

Sunt utilizate două topicuri:

- `tracker` – pentru transmiterea informațiilor despre apropierea autobuzului de la Java către ESP32-C3.
- `confirmation` – pentru transmiterea confirmării urcării de la ESP32-C3 către aplicația Java.

Topicurile complete respectă structura:

`ssatr/<utilizator>/devices/<device_id>/tracker`

`ssatr/<utilizator>/devices/<device_id>/confirmation`

Mesajul transmis de aplicația Java are format JSON:

```json
{
  "near": true,
  "distance_m": 125.5
}
```

Câmpurile reprezintă:
- `near` – indică dacă autobuzul se află în zona de apropiere.
- `distance_m` – distanța calculată față de stația selectată, exprimată în metri.

La confirmarea urcării, placa transmite:

```json
{
  "boarded": true
}
```

Aplicația Java recepționează mesajul și afișează confirmarea urcării.

## 6. Configurare și rulare

### Aplicația Java

1. Deschide proiectul Maven `Tema_04_SSATR` în IntelliJ IDEA.
2. Verifică versiunea JDK utilizată (Java 17 sau mai recentă).
3. Completează în `AppConfig.java` datele de autentificare primite pentru API-ul CTP și RabbitMQ.
4. Configurează topicurile MQTT astfel încât să corespundă celor utilizate de ESP32-C3.
5. Rulează clasa `Main.java`.
6. Selectează linia, direcția și stația dorită.

### ESP32-C3

1. Deschide schița `ESP32_Tracker.ino` în Arduino IDE.
2. Configurează numele și parola rețelei Wi-Fi.
3. Verifică brokerul MQTT și topicurile utilizate.
4. Selectează placa ESP32-C3 Super Mini și portul serial corespunzător.
5. Încarcă programul pe placă.
6. Deschide Serial Monitor pentru verificarea conexiunilor și a mesajelor recepționate.

**Important:** Datele de autentificare pentru API, RabbitMQ și rețeaua Wi-Fi trebuie completate local. Acestea nu trebuie publicate în repository-ul GitHub.

## 7. Rezultatul implementării

Sistemul realizează comunicarea cap-coadă între aplicația Java și placa ESP32-C3.

Au fost verificate:
- recepționarea pozițiilor vehiculelor prin RabbitMQ;
- selectarea liniei, direcției și stației;
- identificarea autobuzelor și calcularea distanțelor;
- transmiterea informațiilor prin MQTT;
- semnalizarea apropierii autobuzului prin LED;
- detectarea apăsării butonului BOOT prin întrerupere;
- confirmarea urcării și recepționarea acesteia în aplicația Java;
- organizarea activităților de pe ESP32-C3 în taskuri FreeRTOS.