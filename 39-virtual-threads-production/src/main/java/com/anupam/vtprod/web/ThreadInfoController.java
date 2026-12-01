package com.anupam.vtprod.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reports which kind of thread handled the request.
 *
 * @author Anupam
 */
@RestController
public class ThreadInfoController {

    /**
     * Describes the current request thread.
     *
     * @return thread name and whether it is virtual
     */
    @GetMapping("/api/thread")
    public Map<String, Object> thread() {
        Thread t = Thread.currentThread();
        return Map.of("name", t.getName(), "virtual", t.isVirtual());
    }
}
