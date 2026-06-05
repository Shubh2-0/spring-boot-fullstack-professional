package com.example.demo.worker;

import com.example.demo.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class WorkerService {

    private static final Logger log = LoggerFactory.getLogger(WorkerService.class);

    private final WorkerRepository workerRepository;
    private final RedisTemplate<String, Object> redisTemplate;

    public WorkerService(WorkerRepository workerRepository, RedisTemplate<String, Object> redisTemplate) {
        this.workerRepository = workerRepository;
        this.redisTemplate = redisTemplate;
    }

    @Transactional
    public Worker createWorker(Worker worker) {
        worker.setActive(true);
        return workerRepository.save(worker);
    }

    @Transactional
    public Worker updateWorker(Long id, Worker details) {
        Worker worker = workerRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Worker not found with id: " + id));

        worker.setName(details.getName());
        worker.setPhone(details.getPhone());
        worker.setDesignation(details.getDesignation());
        worker.setDailyWageRate(details.getDailyWageRate());
        worker.setActive(details.isActive());

        Worker saved = workerRepository.save(worker);

        // Cache Invalidation: Invalidate any active worker cache entry if they are currently clocked in
        String cacheKey = "active_worker:" + id;
        try {
            Boolean hasKey = redisTemplate.hasKey(cacheKey);
            if (Boolean.TRUE.equals(hasKey)) {
                redisTemplate.delete(cacheKey);
                log.info("Invalidated stale active cache for worker ID: {}", id);
            }
        } catch (Exception e) {
            log.warn("Failed to invalidate cache for worker {} due to Redis error: {}", id, e.getMessage());
        }

        return saved;
    }

    public Worker getWorkerById(Long id) {
        return workerRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Worker not found with id: " + id));
    }

    public List<Worker> getAllWorkers() {
        return workerRepository.findAll();
    }
}
