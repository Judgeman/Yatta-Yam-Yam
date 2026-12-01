package com.nameapp.service.menuimport;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

/** The recognized menu as an editable form: the user ticks, corrects and then saves the rows. */
public class MenuImportForm {

    private List<Row> rows = new ArrayList<>();

    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) { this.rows = rows; }

    public static class Row {
        // Unticked rows are not submitted at all, so the default must be "not included"
        private boolean include;
        private String name;
        private String price;
        private String description;
        private List<DayOfWeek> days = new ArrayList<>();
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
        public boolean isDuplicate() { return duplicate; }
        public void setDuplicate(boolean duplicate) { this.duplicate = duplicate; }
    }
}
