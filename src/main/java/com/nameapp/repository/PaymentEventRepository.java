package com.nameapp.repository;

import com.nameapp.model.PaymentEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {

    /** Newest first, for the list of last transactions */
    List<PaymentEvent> findByCreatedAtAfterOrderByCreatedAtDescIdDesc(LocalDateTime after);

    List<PaymentEvent> findAllByOrderByCreatedAtDescIdDesc();

    /** Selections with at least one event: the others were marked before events were recorded */
    @Query("select distinct e.selectionId from PaymentEvent e")
    List<Long> findDistinctSelectionIds();
}
