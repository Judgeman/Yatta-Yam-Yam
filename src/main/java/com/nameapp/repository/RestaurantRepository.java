package com.nameapp.repository;

import com.nameapp.model.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

    // Restaurants whose address and phone numbers are kept in this phone book entry
    List<Restaurant> findByContact_Id(Long contactId);
}
