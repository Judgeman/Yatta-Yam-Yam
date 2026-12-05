package com.nameapp.repository;

import com.nameapp.model.ItemList;
import com.nameapp.model.SelectionItem;
import com.nameapp.model.UserOrderSelection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;

public interface SelectionItemRepository extends JpaRepository<SelectionItem, Long> {
    List<SelectionItem> findBySelection(UserOrderSelection selection);

    boolean existsByItem_Id(Long itemId);

    List<SelectionItem> findByItem_Id(Long itemId);

    boolean existsByOptions_Id(Long optionId);

    // Items of a list that someone has ordered (they can't be deleted any more)
    @Query("select distinct si.item.id from SelectionItem si where si.item.itemList = :list")
    Set<Long> findOrderedItemIds(@Param("list") ItemList list);
}
