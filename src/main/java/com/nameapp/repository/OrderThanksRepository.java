package com.nameapp.repository;

import com.nameapp.model.AppUser;
import com.nameapp.model.FoodOrder;
import com.nameapp.model.OrderThanks;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface OrderThanksRepository extends JpaRepository<OrderThanks, Long> {

    boolean existsByOrderAndUser(FoodOrder order, AppUser user);

    /** Everyone who thanked for an order, in the order they did */
    List<OrderThanks> findByOrderOrderByCreatedAtAscIdAsc(FoodOrder order);

    /** Thanks said since a moment, oldest first (the card on the dashboard) */
    List<OrderThanks> findByCreatedAtAfterOrderByCreatedAtAscIdAsc(LocalDateTime after);

    /** Thanks for orders dated in a period (Wrapped) */
    List<OrderThanks> findByOrder_OrderDateBetween(LocalDate from, LocalDate to);
}
