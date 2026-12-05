package com.nameapp.service;

import com.nameapp.model.Item;
import com.nameapp.model.ItemCategory;
import com.nameapp.model.ItemList;
import com.nameapp.repository.ItemCategoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Categories of a menu list ("Lunch menu", "Pizza"): add, rename, reorder, delete,
 * and put items into them. Who may do that is checked by the controllers
 * (only the list's creator).
 */
@Service
@Transactional
public class ItemCategoryService {

    /** More would only be a mistake (e.g. a menu import that made a section of every dish). */
    public static final int MAX_CATEGORIES = 50;

    private final ItemCategoryRepository categoryRepo;

    public ItemCategoryService(ItemCategoryRepository categoryRepo) {
        this.categoryRepo = categoryRepo;
    }

    /** Thrown for input that can't be saved; the message is shown to the user. */
    public static class CategoryException extends RuntimeException {
        public CategoryException(String message) {
            super(message);
        }
    }

    /** The category with this id, if it belongs to the list. */
    public Optional<ItemCategory> find(ItemList list, Long categoryId) {
        if (categoryId == null) return Optional.empty();
        return list.getCategories().stream().filter(c -> c.getId().equals(categoryId)).findFirst();
    }

    /** The list's category with this name (ignoring case and extra spaces). */
    public Optional<ItemCategory> findByName(ItemList list, String name) {
        String key = normalize(name);
        if (key.isEmpty()) return Optional.empty();
        return list.getCategories().stream().filter(c -> normalize(c.getName()).equals(key)).findFirst();
    }

    /** Adds a category at the end. */
    public ItemCategory add(ItemList list, String name, String note) {
        String cleanName = cleanName(name);
        if (findByName(list, cleanName).isPresent()) {
            throw new CategoryException("There is already a category called \"" + cleanName + "\".");
        }
        return create(list, cleanName, note);
    }

    /**
     * The list's category with this name, created at the end if there is none yet
     * (menu import). An existing category without a note gets the note given here.
     */
    public ItemCategory findOrCreate(ItemList list, String name, String note) {
        String cleanName = cleanName(name);
        Optional<ItemCategory> existing = findByName(list, cleanName);
        if (existing.isPresent()) {
            ItemCategory category = existing.get();
            if (category.getNote() == null) category.setNote(cleanNote(note));
            return category;
        }
        return create(list, cleanName, note);
    }

    private ItemCategory create(ItemList list, String cleanName, String note) {
        if (list.getCategories().size() >= MAX_CATEGORIES) {
            throw new CategoryException("A list can have at most " + MAX_CATEGORIES + " categories.");
        }
        ItemCategory category = new ItemCategory();
        category.setName(cleanName);
        category.setNote(cleanNote(note));
        category.setPosition(list.getCategories().stream().mapToInt(ItemCategory::getPosition).max().orElse(-1) + 1);
        category.setItemList(list);
        // Saved right away so that items can refer to it in the same transaction
        categoryRepo.save(category);
        list.getCategories().add(category);
        return category;
    }

    public void update(ItemList list, Long categoryId, String name, String note) {
        ItemCategory category = find(list, categoryId).orElseThrow(() -> new CategoryException("This category no longer exists."));
        String cleanName = cleanName(name);
        Optional<ItemCategory> sameName = findByName(list, cleanName);
        if (sameName.isPresent() && !sameName.get().getId().equals(category.getId())) {
            throw new CategoryException("There is already a category called \"" + cleanName + "\".");
        }
        category.setName(cleanName);
        category.setNote(cleanNote(note));
    }

    /** Moves the category one place up (towards the top of the menu) or down. */
    public void move(ItemList list, Long categoryId, boolean up) {
        List<ItemCategory> ordered = new ArrayList<>(list.getCategories());
        ordered.sort(Comparator.comparingInt(ItemCategory::getPosition).thenComparing(ItemCategory::getId));
        int index = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).getId().equals(categoryId)) index = i;
        }
        int target = up ? index - 1 : index + 1;
        if (index < 0 || target < 0 || target >= ordered.size()) return;
        Collections.swap(ordered, index, target);
        for (int i = 0; i < ordered.size(); i++) ordered.get(i).setPosition(i);
    }

    /** Deletes the category; its items stay in the list, without a category. */
    public void delete(ItemList list, Long categoryId) {
        find(list, categoryId).ifPresent(category -> {
            for (Item item : list.getItems()) {
                if (item.getCategory() != null && item.getCategory().getId().equals(category.getId())) {
                    item.setCategory(null);
                }
            }
            // orphanRemoval deletes it; the items are updated before that
            list.getCategories().remove(category);
        });
    }

    /**
     * Puts items into categories at once: item id → category id (null = no category).
     * Items and categories of other lists are ignored. Returns how many items changed.
     */
    public int assign(ItemList list, Map<Long, Long> categoryByItem) {
        int changed = 0;
        for (Item item : list.getItems()) {
            if (!categoryByItem.containsKey(item.getId())) continue;
            ItemCategory category = find(list, categoryByItem.get(item.getId())).orElse(null);
            Long before = item.getCategory() != null ? item.getCategory().getId() : null;
            Long after = category != null ? category.getId() : null;
            if (!Objects.equals(before, after)) {
                item.setCategory(category);
                changed++;
            }
        }
        return changed;
    }

    private static String cleanName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) throw new CategoryException("Please enter a name for the category.");
        return limit(clean, ItemCategory.MAX_NAME_LENGTH);
    }

    private static String cleanNote(String note) {
        if (note == null || note.isBlank()) return null;
        return limit(note.trim().replaceAll("\\s+", " "), ItemCategory.MAX_NOTE_LENGTH);
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).trim();
    }

    static String normalize(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
