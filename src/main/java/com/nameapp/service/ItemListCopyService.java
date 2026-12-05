package com.nameapp.service;

import com.nameapp.model.*;
import com.nameapp.repository.ItemListRepository;
import com.nameapp.repository.ItemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

/**
 * Copies an item list, e.g. when the restaurant changes its prices: the orders that use
 * the old list must keep the old prices (orders don't keep their own copy of the items),
 * so the new prices go into a copy, which new orders use from then on.
 */
@Service
@Transactional
public class ItemListCopyService {

    public static final int MAX_NAME_LENGTH = 100;

    private final ItemListRepository itemListRepo;
    private final ItemRepository itemRepo;
    private final MenuAttachmentService attachmentService;

    public ItemListCopyService(ItemListRepository itemListRepo, ItemRepository itemRepo,
                               MenuAttachmentService attachmentService) {
        this.itemListRepo = itemListRepo;
        this.itemRepo = itemRepo;
        this.attachmentService = attachmentService;
    }

    /**
     * A new list with everything of the source: its categories, its items with options,
     * weekdays, descriptions and pictures, and the restaurant's menu (files are copied, so
     * deleting one list's menu leaves the other's). The source stays as it is; hideSource
     * takes it off the "New Order" form, so new orders get the copy.
     *
     * @param name       the copy's name; empty for the source's name
     * @param creator    who copies: the copy's creator, who may change it on the order page
     * @param restaurant the copy's restaurant; null for the source's
     */
    public ItemList copy(ItemList source, String name, AppUser creator, Restaurant restaurant, boolean hideSource) {
        ItemList copy = new ItemList();
        copy.setName(cleanName(name, source.getName()));
        copy.setCreator(creator);
        copy.setRestaurant(restaurant != null ? restaurant : source.getRestaurant());
        copy.setVisible(true);

        Map<Long, ItemCategory> categories = new HashMap<>();
        for (ItemCategory category : source.getCategories()) {
            ItemCategory c = new ItemCategory();
            c.setName(category.getName());
            c.setNote(category.getNote());
            c.setPosition(category.getPosition());
            c.setItemList(copy);
            copy.getCategories().add(c);
            categories.put(category.getId(), c);
        }
        // The categories get their ids here, before the items point to them
        copy = itemListRepo.save(copy);

        for (Item item : source.getItems()) {
            Item i = new Item();
            i.setName(item.getName());
            i.setPrice(item.getPrice());
            i.setDescription(item.getDescription());
            i.setImageUrl(item.getImageUrl());   // deleting an item never deletes its picture
            i.setAvailableDays(item.getAvailableDays());
            i.setCategory(item.getCategory() != null ? categories.get(item.getCategory().getId()) : null);
            // Still a suggestion in the copy, unless the one who suggested it now owns the list
            if (item.getSuggestedBy() != null && !isSame(item.getSuggestedBy(), creator)) {
                i.setSuggestedBy(item.getSuggestedBy());
            }
            for (ItemOption option : item.getOptions()) {
                ItemOption o = new ItemOption(option.getName(), option.getPrice());
                o.setPosition(option.getPosition());
                o.setItem(i);
                i.getOptions().add(o);
            }
            i.setItemList(copy);
            copy.getItems().add(itemRepo.save(i));
        }

        attachmentService.copyAll(source, copy);

        if (hideSource && source.isVisible()) {
            source.setVisible(false);
            itemListRepo.save(source);
        }
        return copy;
    }

    /** The name as stored: trimmed, at most 100 characters, the fallback when empty. */
    static String cleanName(String name, String fallback) {
        String n = name != null && !name.isBlank() ? name : fallback;
        n = n == null ? "" : n.trim().replaceAll("\\s+", " ");
        return n.length() <= MAX_NAME_LENGTH ? n : n.substring(0, MAX_NAME_LENGTH).trim();
    }

    private static boolean isSame(AppUser a, AppUser b) {
        return a != null && b != null && a.getId() != null && a.getId().equals(b.getId());
    }
}
