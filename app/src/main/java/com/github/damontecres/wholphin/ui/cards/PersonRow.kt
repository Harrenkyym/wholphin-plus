package com.github.damontecres.wholphin.ui.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.data.model.Person
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.rememberInt

@Composable
fun PersonRow(
    people: List<Person>,
    onClick: (Person) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes title: Int = R.string.people_title,
    onLongClick: ((Int, Person) -> Unit)? = null,
    extraCasts: List<Pair<String, List<Person>>> = emptyList(),
) {
    // Wholphin+: "Reparto" (who acts) and "Equipo técnico" (direction, writing, production, music,
    // cinematography, editing...) as two rows, when there are both
    val cast =
        people.filter {
            it.type == org.jellyfin.sdk.model.api.PersonKind.ACTOR ||
                it.type == org.jellyfin.sdk.model.api.PersonKind.GUEST_STAR
        }
    // Direction, writing, music, cinematography and the other awarded jobs; production last
    val crewOrder =
        listOf(
            org.jellyfin.sdk.model.api.PersonKind.DIRECTOR,
            org.jellyfin.sdk.model.api.PersonKind.WRITER,
            org.jellyfin.sdk.model.api.PersonKind.COMPOSER,
            org.jellyfin.sdk.model.api.PersonKind.UNKNOWN,
            org.jellyfin.sdk.model.api.PersonKind.EDITOR,
        )
    val crew =
        people
            .filter { it !in cast }
            .sortedBy {
                if (it.type == org.jellyfin.sdk.model.api.PersonKind.PRODUCER) 99 else crewOrder.indexOf(it.type).let { i -> if (i < 0) 50 else i }
            }
    if (title == R.string.people_title && cast.isNotEmpty() && crew.isNotEmpty()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier,
        ) {
            // Co-productions with another "original" cast (Klaus in Spanish): its own row after it
            PersonRowSection(if (extraCasts.isEmpty()) "Reparto" else "Reparto original", cast, people, onClick, onLongClick)
            extraCasts.forEach { (castTitle, castPeople) ->
                PersonRowSection(castTitle, castPeople, castPeople, { if (it.id != NO_PAGE) onClick(it) }, null)
            }
            // Under each name only the job, in Spanish (TMDB's role text can be "Screenplay" or a
            // character); the jobs Jellyfin has no type for keep their role (already in Spanish)
            val crewShown = crew.withJobs()
            PersonRowSection("Equipo técnico", crewShown, crewShown, onClick, onLongClick)
        }
        return
    }
    val firstFocus = remember { FocusRequester() }
    var position by rememberInt()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 8.dp),
        )
        LazyRow(
            state = rememberLazyListState(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(8.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(people) { index, person ->
                PersonCard(
                    person = person,
                    onClick = {
                        position = index
                        onClick.invoke(person)
                    },
                    onLongClick = {
                        position = index
                        onLongClick?.invoke(index, person)
                    },
                    modifier =
                        Modifier
                            .width(personRowCardWidth)
                            .ifElse(index == position, Modifier.focusRequester(firstFocus))
                            .animateItem(),
                )
            }
        }
    }
}

/** Under each name only the job, in Spanish */
private fun List<Person>.withJobs(): List<Person> =
    map {
        val job =
            when (it.type) {
                org.jellyfin.sdk.model.api.PersonKind.WRITER -> "Guionista"
                org.jellyfin.sdk.model.api.PersonKind.DIRECTOR -> "Dirección"
                org.jellyfin.sdk.model.api.PersonKind.PRODUCER -> "Producción"
                org.jellyfin.sdk.model.api.PersonKind.COMPOSER -> "Música"
                org.jellyfin.sdk.model.api.PersonKind.EDITOR -> "Montaje"
                else -> it.role
            }
        it.copy(role = job)
    }

/**
 * An episode's people in three rows: "Reparto" (the regulars), "Estrellas invitadas" and, apart,
 * "Equipo técnico". [castFocus] goes to the first row and [guestFocus] to the guests' one.
 */
@Composable
fun EpisodePeople(
    people: List<Person>,
    onClick: (Person) -> Unit,
    castFocus: FocusRequester,
    guestFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val kinds = org.jellyfin.sdk.model.api.PersonKind.entries
    val cast = remember(people) { people.filter { it.type == org.jellyfin.sdk.model.api.PersonKind.ACTOR } }
    val guests = remember(people) { people.filter { it.type == org.jellyfin.sdk.model.api.PersonKind.GUEST_STAR } }
    val crew =
        remember(people) {
            val order =
                listOf(
                    org.jellyfin.sdk.model.api.PersonKind.DIRECTOR,
                    org.jellyfin.sdk.model.api.PersonKind.WRITER,
                    org.jellyfin.sdk.model.api.PersonKind.COMPOSER,
                    org.jellyfin.sdk.model.api.PersonKind.UNKNOWN,
                    org.jellyfin.sdk.model.api.PersonKind.EDITOR,
                )
            people
                .filter { it !in cast && it !in guests }
                .sortedBy { p ->
                    if (p.type == org.jellyfin.sdk.model.api.PersonKind.PRODUCER) kinds.size + 1 else order.indexOf(p.type).let { if (it < 0) kinds.size else it }
                }.withJobs()
        }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        val rows = listOf("Reparto" to cast, "Estrellas invitadas" to guests, "Equipo técnico" to crew).filter { it.second.isNotEmpty() }
        rows.forEachIndexed { i, (title, list) ->
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .ifElse(list === guests, Modifier.focusRequester(guestFocus))
                        .ifElse(i == 0 && list !== guests, Modifier.focusRequester(castFocus)),
            ) {
                PersonRowSection(title, list, list, onClick, null)
            }
        }
    }
}

/** One titled row of people; indexes given back are those of [all] */
@Composable
private fun PersonRowSection(
    title: String,
    people: List<Person>,
    all: List<Person>,
    onClick: (Person) -> Unit,
    onLongClick: ((Int, Person) -> Unit)?,
) {
    val firstFocus = remember { FocusRequester() }
    var position by rememberInt()
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 8.dp),
    )
    LazyRow(
        state = rememberLazyListState(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRestorer(firstFocus),
    ) {
        itemsIndexed(people) { index, person ->
            PersonCard(
                person = person,
                onClick = {
                    position = index
                    onClick.invoke(person)
                },
                onLongClick = {
                    position = index
                    onLongClick?.invoke(all.indexOf(person), person)
                },
                modifier =
                    Modifier
                        .width(personRowCardWidth)
                        .ifElse(index == position, Modifier.focusRequester(firstFocus))
                        .animateItem(),
            )
        }
    }
}

@Composable
fun DiscoverPersonRow(
    people: List<DiscoverItem>,
    onClick: (DiscoverItem) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes title: Int = R.string.people_title,
    onLongClick: ((Int, DiscoverItem) -> Unit)? = null,
) {
    val firstFocus = remember { FocusRequester() }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        LazyRow(
            state = rememberLazyListState(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(8.dp),
            modifier =
                Modifier
                    .padding(start = 16.dp)
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(people) { index, person ->
                PersonCard(
                    name = person.title,
                    role = person.subtitle,
                    imageUrl = person.posterUrl,
                    favorite = false,
                    onClick = { onClick.invoke(person) },
                    onLongClick = { onLongClick?.invoke(index, person) },
                    modifier =
                        Modifier
                            .width(personRowCardWidth)
                            .ifElse(index == 0, Modifier.focusRequester(firstFocus))
                            .animateItem(),
                )
            }
        }
    }
}

val personRowCardWidth = 108.dp
