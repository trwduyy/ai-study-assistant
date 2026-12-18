package com.aistudy.assistant.ai.service;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Thread-safe bounded LRU cache with monotonic nano-time TTL expiration.
 */
public class BoundedTtlCache<K, V> {

    private final int maxEntries;
    private final long ttlNanos;
    private final LongSupplier nanoClock;
    private final Map<K, CacheEntry<V>> storage;

    public BoundedTtlCache(int maxEntries, long ttlSeconds) {
        this(maxEntries, ttlSeconds, System::nanoTime);
    }

    BoundedTtlCache(int maxEntries, long ttlSeconds, LongSupplier nanoClock) {
        this.maxEntries = Math.max(0, maxEntries);
        this.ttlNanos = Math.max(0L, ttlSeconds) * 1_000_000_000L;
        this.nanoClock = nanoClock != null ? nanoClock : System::nanoTime;
        int initialCapacity = Math.min(Math.max(this.maxEntries, 16), 256);
        this.storage = new LinkedHashMap<>(initialCapacity, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, CacheEntry<V>> eldest) {
                return BoundedTtlCache.this.maxEntries > 0 && size() > BoundedTtlCache.this.maxEntries;
            }
        };
    }

    public V get(K key) {
        if (key == null || maxEntries <= 0 || ttlNanos <= 0L) {
            return null;
        }
        long now = nanoClock.getAsLong();
        synchronized (storage) {
            CacheEntry<V> entry = storage.get(key);
            if (entry == null) {
                return null;
            }
            if (now >= entry.expiresAtNanos()) {
                storage.remove(key);
                return null;
            }
            return entry.value();
        }
    }

    public void put(K key, V value) {
        if (key == null || value == null || maxEntries <= 0 || ttlNanos <= 0L) {
            return;
        }
        long expiresAt = nanoClock.getAsLong() + ttlNanos;
        synchronized (storage) {
            storage.put(key, new CacheEntry<>(value, expiresAt));
        }
    }

    public void invalidate(K key) {
        if (key == null) {
            return;
        }
        synchronized (storage) {
            storage.remove(key);
        }
    }

    public void invalidateIf(Predicate<K> predicate) {
        if (predicate == null) {
            return;
        }
        synchronized (storage) {
            Iterator<Map.Entry<K, CacheEntry<V>>> iterator = storage.entrySet().iterator();
            while (iterator.hasNext()) {
                if (predicate.test(iterator.next().getKey())) {
                    iterator.remove();
                }
            }
        }
    }

    public void clear() {
        synchronized (storage) {
            storage.clear();
        }
    }

    public int size() {
        synchronized (storage) {
            return storage.size();
        }
    }

    private record CacheEntry<V>(V value, long expiresAtNanos) {
    }
}
