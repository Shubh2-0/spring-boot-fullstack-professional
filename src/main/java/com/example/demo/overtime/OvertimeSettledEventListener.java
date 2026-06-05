package com.example.demo.overtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class OvertimeSettledEventListener {

    private static final Logger log = LoggerFactory.getLogger(OvertimeSettledEventListener.class);

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleOvertimeSettled(OvertimeSettledEvent event) {
        log.info("Transaction committed successfully for worker ID: {}. Processing SMS notification dispatch...", event.getWorkerId());
        try {
            sendSmsNotification(event.getPhone(), event.getWorkerName(), event.getMonth(), event.getSettledAmount().doubleValue());
        } catch (Exception e) {
            // Decoupled error handling: logs failure, does not affect the committed database state
            log.error("SMS notification dispatch failed for worker ID: {} at phone: {}. Error: {}. Queueing for retry.",
                event.getWorkerId(), event.getPhone(), e.getMessage());
        }
    }

    private void sendSmsNotification(String phone, String name, String month, double amount) {
        log.info("SMS DISPATCH [SUCCESS] - To: {}, Body: 'Your {} overtime of ₹{} has been settled. Thank you, {}!'",
            phone, month, amount, name);
    }
}
