package com.anupam.globalratelimiter.memory;

import com.anupam.globalratelimiter.core.LeaseStore;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory {@link LeaseStore} with the same semantics as the Redis one: a balance with a TTL
 * that is refreshed on every credit, and a lock with a TTL.
 *
 * @author Anupam
 */
public class InMemoryLeaseStore implements LeaseStore {

    private static final class Lease {
        long balance;
        long expiresAtMs;
    }

    private final Clock clock;
    private final Map<String, Lease> leases = new HashMap<>();
    private final Map<String, Long> locks = new HashMap<>();

    /**
     * Creates a store.
     *
     * @param clock time source
     */
    public InMemoryLeaseStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized long spend(String leaseKey, long n) {
        Lease lease = live(leaseKey);
        if (lease == null || lease.balance < n) {
            return -1;
        }
        lease.balance -= n;
        return lease.balance;
    }

    @Override
    public synchronized void credit(String leaseKey, long tokens, long ttlMs) {
        Lease lease = live(leaseKey);
        if (lease == null) {
            lease = new Lease();
            leases.put(leaseKey, lease);
        }
        lease.balance += tokens;
        lease.expiresAtMs = clock.millis() + ttlMs;
    }

    @Override
    public synchronized boolean tryAcquireRenewal(String lockKey, long ttlMs) {
        Long expiresAt = locks.get(lockKey);
        long now = clock.millis();
        if (expiresAt != null && expiresAt > now) {
            return false;
        }
        locks.put(lockKey, now + ttlMs);
        return true;
    }

    @Override
    public synchronized void releaseRenewal(String lockKey) {
        locks.remove(lockKey);
    }

    /**
     * Current balance of a lease, 0 if absent or expired. Intended for tests.
     *
     * @param leaseKey full lease key
     * @return the balance
     */
    public synchronized long balance(String leaseKey) {
        Lease lease = live(leaseKey);
        return lease == null ? 0 : lease.balance;
    }

    private Lease live(String leaseKey) {
        Lease lease = leases.get(leaseKey);
        if (lease != null && lease.expiresAtMs <= clock.millis()) {
            leases.remove(leaseKey);
            return null;
        }
        return lease;
    }
}
