package com.nameapp.repository;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.OrderNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderNoteRepository extends JpaRepository<OrderNote, Long> {

    Optional<OrderNote> findByOrderAndUser(FoodOrder order, AppUser user);

    /** All notes of an order in the order they were first written */
    List<OrderNote> findByOrderOrderByIdAsc(FoodOrder order);

    /** Notes of several orders at once (note counts on the dashboard) */
    List<OrderNote> findByOrderIn(Collection<FoodOrder> orders);
}
