
package org.example.tracker;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class Vehicle {

    public String id;
    public String label;

    @JsonProperty("route_id")
    public int routeId;

    @JsonProperty("trip_id")
    public String tripId;

    public String line;
    public String headsign;

    @JsonProperty("lat")
    public double latitude;

    @JsonProperty("lon")
    public double longitude;

    public double speed;
    public String timestamp;
    public int age;
}
