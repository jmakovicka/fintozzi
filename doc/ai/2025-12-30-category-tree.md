Can you give an example on how to store and render the Category data based on your suggestion below?

Hierarchical Categories: The old app used complex SQL recursive queries or loaded everything into memory to build the tree.
Solution: Store a parentId in your Room entity. In your UI (Compose), it is very easy to render recursive trees or indented lists compared to the old ExpandableListView.


To implement this modern approach, we are shifting from the **Nested Set Model** (Left/Right columns) used in the legacy SQL to the **Adjacency List Model** (Parent ID).

This approach is much easier to manage in code (moving a category is just changing one `Long` ID) and performs perfectly fine on modern devices for datasets of this size (typically < 500 categories).

Here is the complete implementation strategy.

### 1. The Database Layer (Room)

First, you need to update your Entity to include `parentId`.

**Note:** Since your legacy database relies on `left`/`right`, you will need to populate this new `parentId` column during your first run (see Step 2).

```kotlin
@Entity(
    tableName = "category",
    // Add an index on parentId to make fetching children fast
    indices = [Index(value = ["parent_id"])]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id") val id: Long = 0,
    
    @ColumnInfo(name = "title") val title: String,
    
    // The Modern Approach: Reference the parent directly
    @ColumnInfo(name = "parent_id") val parentId: Long? = null, 
    
    // Keep these temporarily if you need them for logic, 
    // but eventually, you can deprecate them.
    @ColumnInfo(name = "left") val left: Int = 0, 
    @ColumnInfo(name = "right") val right: Int = 0,
    
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
```

### 2. The Migration Logic (Critical)

Since you are importing the old `financisto.db`, the `parent_id` column will be empty (or non-existent). You need a one-time SQL query to calculate the `parent_id` based on the old `left`/`right` logic.

You can run this via `SupportSQLiteDatabase` in a Room Callback, or just execute it manually if you are preparing the DB file on a desktop:

```sql
-- Logic: The direct parent is the node that surrounds the child (left < child.left)
-- and is the "closest" (highest 'left' value among all ancestors).

ALTER TABLE category ADD COLUMN parent_id INTEGER DEFAULT NULL;

UPDATE category AS c
SET parent_id = (
    SELECT parent._id
    FROM category AS parent
    WHERE parent.left < c.left AND parent.right > c.right
    ORDER BY parent.left DESC -- Closest ancestor
    LIMIT 1
);
```

### 3. The Domain Model

In your UI layer, you don't want to work with a flat list of `CategoryEntity`. You want a recursive tree structure.

```kotlin
// A pure Kotlin class to hold the tree structure
data class CategoryNode(
    val id: Long,
    val title: String,
    val children: List<CategoryNode>,
    val isExpanded: Boolean = false // Useful for UI state
)
```

**The Helper Function to Build the Tree:**
This converts the flat List from Room into a Tree.

```kotlin
fun buildCategoryTree(entities: List<CategoryEntity>): List<CategoryNode> {
    // 1. Group by parentId
    val grouped = entities.groupBy { it.parentId }

    // 2. Recursive function to build nodes
    fun buildNode(entity: CategoryEntity): CategoryNode {
        val childrenEntities = grouped[entity.id] ?: emptyList()
        val childrenNodes = childrenEntities.map { buildNode(it) }
        return CategoryNode(entity.id, entity.title, childrenNodes)
    }

    // 3. Find roots (items where parentId is null or 0)
    // Note: Financisto legacy often used 0 as "No Parent"
    val rootEntities = grouped[null] ?: grouped[0L] ?: emptyList()
    
    return rootEntities.map { buildNode(it) }
}
```

### 4. The UI Layer (Jetpack Compose)

Rendering recursive trees in Compose is elegant. We can create a Composable that calls itself for the children.

**The Recursive Composable:**

```kotlin
@Composable
fun CategoryTreeList(
    nodes: List<CategoryNode>,
    onCategoryClick: (Long) -> Unit
) {
    // Use LazyColumn for the main scroll capability
    LazyColumn {
        items(nodes) { node ->
            CategoryNodeItem(
                node = node,
                depth = 0, // Start at depth 0
                onClick = onCategoryClick
            )
        }
    }
}

@Composable
fun CategoryNodeItem(
    node: CategoryNode,
    depth: Int,
    onClick: (Long) -> Unit
) {
    // Local state to handle expanding/collapsing this specific node
    var expanded by remember { mutableStateOf(false) }
    
    // 1. The Row for the current Category
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(node.id) }
            .padding(vertical = 8.dp)
            .padding(start = (16 * depth).dp), // Indent based on depth
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Expand/Collapse Icon
        if (node.children.isNotEmpty()) {
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                    contentDescription = "Expand"
                )
            }
        } else {
            // Spacer to align leaf nodes with parent text
            Spacer(modifier = Modifier.width(48.dp))
        }

        Text(
            text = node.title,
            style = MaterialTheme.typography.bodyLarge
        )
    }

    // 2. The Recursive Call
    // If expanded, render children right below in a Column
    if (expanded) {
        Column {
            node.children.forEach { child ->
                CategoryNodeItem(
                    node = child,
                    depth = depth + 1, // Increase indentation
                    onClick = onClick
                )
            }
        }
    }
}
```

### Why this is better than the original app?
1.  **State Management:** In the old `ExpandableListView`, updating a child and refreshing the UI was a nightmare of adapters. Here, if `expanded` changes, Compose automatically redraws only that section.
2.  **Animations:** You can easily wrap the `if (expanded)` block in `AnimatedVisibility` for smooth slide-down animations without extra code.
3.  **Flexibility:** You can render this tree anywhere (inside a Dialog, a full screen, or a BottomSheet) without being tied to a specific Adapter class.
