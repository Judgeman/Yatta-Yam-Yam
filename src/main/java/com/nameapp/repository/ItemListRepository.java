package com.nameapp.repository;

import com.nameapp.model.ItemList;
import com.nameapp.model.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ItemListRepository extends JpaRepository<ItemList, Long> {

    List<ItemList> findByVisibleTrueOrderByIdDesc();

    List<ItemList> findAllByOrderByIdDesc();

    // A restaurant with lists can't be deleted
    boolean existsByRestaurant(Restaurant restaurant);
}
