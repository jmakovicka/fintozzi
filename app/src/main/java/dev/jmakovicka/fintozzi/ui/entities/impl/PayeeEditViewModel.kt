package dev.jmakovicka.fintozzi.ui.entities.impl

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import dev.jmakovicka.fintozzi.db.entities.PayeeId

@HiltViewModel(assistedFactory = PayeeEditViewModel.Factory::class)
internal class PayeeEditViewModel @AssistedInject constructor(
    @Assisted("payeeId") payeeId: Long?,
    @Assisted("initialTitle") initialTitle: String?,
    payeeRepository: PayeeRepository,
) : BaseSimpleEntityEditViewModel(
    entityId = payeeId,
    maxTitleLength = PayeeRepository.MAX_TITLE_LENGTH,
    loadEntity = { id ->
        payeeRepository.getPayee(PayeeId(id))?.let {
            SimpleEntityEditInitialData(
                title = it.title.orEmpty(),
                isActive = it.isActive,
                aliases = it.aliases.orEmpty(),
            )
        }
    },
    createEntity = { title, isActive, aliases ->
        payeeRepository.createPayee(title = title, isActive = isActive, aliases = aliases).value
    },
    updateEntity = { id, title, isActive, aliases ->
        payeeRepository.updatePayee(
            payeeId = PayeeId(id),
            title = title,
            isActive = isActive,
            aliases = aliases,
        )
    },
    initialTitle = initialTitle,
) {
    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("payeeId") payeeId: Long?,
            @Assisted("initialTitle") initialTitle: String? = null,
        ): PayeeEditViewModel
    }
}
