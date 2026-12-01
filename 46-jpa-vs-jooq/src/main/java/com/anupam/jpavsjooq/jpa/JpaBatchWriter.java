package com.anupam.jpavsjooq.jpa;

import com.anupam.jpavsjooq.domain.NewOrder;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Two ways to insert the same rows with Hibernate. Both use {@code hibernate.jdbc.batch_size=50}
 * from {@code application.yml}; only the id strategy differs. Hibernate has to run an
 * {@code IDENTITY} insert immediately to learn the key, so it cannot batch it. A {@code SEQUENCE}
 * id is known before the insert, so the inserts can be queued and sent in batches.
 *
 * @author Anupam
 */
@Component
public class JpaBatchWriter {

    private final EntityManager entityManager;
    private final int batchSize;

    /**
     * Creates the component.
     *
     * @param entityManager the shared entity manager
     * @param batchSize     flush interval, taken from {@code hibernate.jdbc.batch_size}
     */
    public JpaBatchWriter(EntityManager entityManager,
                          @Value("${spring.jpa.properties.hibernate.jdbc.batch_size}") int batchSize) {
        this.entityManager = entityManager;
        this.batchSize = batchSize;
    }

    /**
     * Inserts into {@code orders} (IDENTITY id), flushing and clearing every {@code batchSize} rows.
     *
     * @param orders rows to insert
     * @return number of rows inserted
     */
    @Transactional
    public int insertWithIdentity(List<NewOrder> orders) {
        int count = 0;
        for (NewOrder order : orders) {
            CustomerEntity customer = entityManager.getReference(CustomerEntity.class, order.customerId());
            entityManager.persist(new OrderEntity(customer, order.status(), order.totalCents(), order.createdAt()));
            if (++count % batchSize == 0) {
                entityManager.flush();
                entityManager.clear();
            }
        }
        entityManager.flush();
        entityManager.clear();
        return count;
    }

    /**
     * Inserts into {@code orders_batched} (SEQUENCE id), flushing and clearing every {@code batchSize} rows.
     *
     * @param orders rows to insert
     * @return number of rows inserted
     */
    @Transactional
    public int insertWithSequence(List<NewOrder> orders) {
        int count = 0;
        for (NewOrder order : orders) {
            entityManager.persist(new BatchedOrderEntity(
                    order.customerId(), order.status(), order.totalCents(), order.createdAt()));
            if (++count % batchSize == 0) {
                entityManager.flush();
                entityManager.clear();
            }
        }
        entityManager.flush();
        entityManager.clear();
        return count;
    }
}
