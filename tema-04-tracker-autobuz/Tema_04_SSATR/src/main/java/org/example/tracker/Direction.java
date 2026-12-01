package org.example.tracker;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public class Direction {

    @JsonProperty("trip_id")
    public String tripId;

    @JsonProperty("direction_id")
    public int directionId;

    public String headsign;

    public List<Stop> stops;
}
