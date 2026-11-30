package livio.rssreader.backend

class IconItem(val name: String, val resourceId: String?, var isChecked: Boolean) {
    override fun toString(): String {
        return this.name
    }

    fun toggleChecked() {
        this.isChecked = !this.isChecked
    }
}
