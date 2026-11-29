package dev.jmakovicka.fintozzi.ui.entities.impl

import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.TagRepository
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.ui.common.displayTitle
import kotlinx.coroutines.flow.map
import javax.inject.Inject

@HiltViewModel
internal class TagListViewModel @Inject constructor(
    tagRepository: TagRepository,
) : BaseSimpleEntityListViewModel(
    itemsFlow = tagRepository.observeAllWithUsage().map { items ->
        items.map { item ->
            SimpleEntityListItem(
                id = item.tag.id.value,
                title = item.tag.displayTitle(),
                isActive = item.tag.isActive,
                transactionCount = item.transactionCount,
                budgetCount = item.budgetCount,
                colorArgb = item.tag.color,
            )
        }
    },
    setItemActive = { id, isActive ->
        tagRepository.setActive(tagId = TagId(id), isActive = isActive)
    },
    deleteItem = { id ->
        tagRepository.deleteTag(TagId(id))
    },
)
