package com.nameapp.repository;

import com.nameapp.model.FoodOrder;
import com.nameapp.model.PaymentEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {

    /** Newest first, for the list of last transactions */
    List<PaymentEvent> findByCreatedAtAfterOrderByCreatedAtDescIdDesc(LocalDateTime after);

    List<PaymentEvent> findAllByOrderByCreatedAtDescIdDesc();

    /** When the latest event of an order with one of the actions happened ("everyone has paid you back") */
    @Query("select max(e.createdAt) from PaymentEvent e where e.order = :order and e.action in :actions")
    LocalDateTime findLatestAt(@Param("order") FoodOrder order,
                               @Param("actions") Collection<PaymentEvent.Action> actions);

    /** Selections with at least one event: the others were marked before events were recorded */
    @Query("select distinct e.selectionId from PaymentEvent e")
    List<Long> findDistinctSelectionIds();
}
