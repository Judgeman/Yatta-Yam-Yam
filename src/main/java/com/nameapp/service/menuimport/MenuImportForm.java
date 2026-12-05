package com.nameapp.service.menuimport;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

/** The recognized menu as an editable form: the user ticks, corrects and then saves the rows. */
public class MenuImportForm {

    private List<Row> rows = new ArrayList<>();
    // Sections found on the menu with their notes; a row's category picks one by name
    private List<Section> sections = new ArrayList<>();

    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) { this.rows = rows; }
    public List<Section> getSections() { return sections; }
    public void setSections(List<Section> sections) { this.sections = sections; }

    public static class Section {
        private String name;
        private String note;
        // Display only: the list already has a category with this name
        private boolean existing;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getNote() { return note; }
        public void setNote(String note) { this.note = note; }
        public boolean isExisting() { return existing; }
        public void setExisting(boolean existing) { this.existing = existing; }
    }

    public static class Row {
        // Unticked rows are not submitted at all, so the default must be "not included"
        private boolean include;
        private String name;
        private String price;
        private String description;
        private List<DayOfWeek> days = new ArrayList<>();
        // Name of the category; empty = none, a new name creates the category
        private String category;
        // Display only: an item with this name is already in the list
        private boolean duplicate;

        public boolean isInclude() { return include; }
        public void setInclude(boolean include) { this.include = include; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getPrice() { return price; }
        public void setPrice(String price) { this.price = price; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public List<DayOfWeek> getDays() { return days; }
        public void setDays(List<DayOfWeek> days) { this.days = days != null ? days : new ArrayList<>(); }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public boolean isDuplicate() { return duplicate; }
        public void setDuplicate(boolean duplicate) { this.duplicate = duplicate; }
    }
}
