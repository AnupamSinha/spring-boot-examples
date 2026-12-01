package com.anupam.idgen.controller;

import com.anupam.idgen.dto.DecodedSnowflakeResponse;
import com.anupam.idgen.dto.SnowflakeIdResponse;
import com.anupam.idgen.dto.UuidResponse;
import com.anupam.idgen.service.SnowflakeDecoder;
import com.anupam.idgen.service.SnowflakeIdGenerator;
import com.anupam.idgen.service.UuidV7Generator;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * REST endpoints for generating and decoding IDs.
 * <p>
 * Snowflake IDs are returned and accepted as strings, not JSON numbers. JavaScript parses
 * JSON numbers as doubles, which represent integers exactly only up to 2^53 - 1, while a
 * Snowflake ID can use up to 63 bits. A numeric ID would be silently rounded in a browser.
 * </p>
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/ids")
public class IdController {

    private final SnowflakeIdGenerator snowflake;
    private final UuidV7Generator uuidV7;

    /**
     * Creates the controller.
     *
     * @param snowflake Snowflake generator
     * @param uuidV7    UUID v7 generator
     */
    public IdController(SnowflakeIdGenerator snowflake, UuidV7Generator uuidV7) {
        this.snowflake = snowflake;
        this.uuidV7 = uuidV7;
    }

    /**
     * Generates a Snowflake ID.
     *
     * @return the ID as a string
     */
    @GetMapping("/snowflake")
    public SnowflakeIdResponse snowflake() {
        return new SnowflakeIdResponse(Long.toString(snowflake.nextId()));
    }

    /**
     * Generates a UUID v7.
     *
     * @return the UUID in canonical text form
     */
    @GetMapping("/uuidv7")
    public UuidResponse uuidV7() {
        return new UuidResponse(uuidV7.next().toString());
    }

    /**
     * Decodes a Snowflake ID.
     *
     * @param id the ID as a decimal string
     * @return timestamp, machine ID and sequence
     * @throws ResponseStatusException with status 400 if the value is not a non-negative 64-bit integer
     */
    @GetMapping("/snowflake/{id}/decode")
    public DecodedSnowflakeResponse decode(@PathVariable String id) {
        long value;
        SnowflakeDecoder.DecodedId decoded;
        try {
            value = Long.parseLong(id);
            decoded = SnowflakeDecoder.decode(value);
        } catch (IllegalArgumentException e) { // also covers NumberFormatException
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Snowflake ID: " + id);
        }
        return new DecodedSnowflakeResponse(Long.toString(value), decoded.timestamp(),
                decoded.machineId(), decoded.sequence());
    }
}
