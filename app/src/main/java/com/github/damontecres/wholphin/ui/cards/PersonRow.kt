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
    val crew = people.filter { it !in cast }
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

/** The order of the crew: direction, writing, the original work, music, other jobs, editing, production */
private fun jobOrder(type: org.jellyfin.sdk.model.api.PersonKind): Int =
    when (type) {
        org.jellyfin.sdk.model.api.PersonKind.DIRECTOR -> 0
        org.jellyfin.sdk.model.api.PersonKind.WRITER -> 1
        org.jellyfin.sdk.model.api.PersonKind.AUTHOR -> 2
        org.jellyfin.sdk.model.api.PersonKind.COMPOSER -> 3
        org.jellyfin.sdk.model.api.PersonKind.UNKNOWN -> 4
        org.jellyfin.sdk.model.api.PersonKind.EDITOR -> 5
        org.jellyfin.sdk.model.api.PersonKind.PRODUCER -> 9
        else -> 6
    }

/**
 * The crew with one card per person and, under the name, only their jobs in Spanish ("Dirección ·
 * Guionista"). The server's own text is kept for "Obra original" and the jobs Jellyfin has no type for.
 */
private fun List<Person>.withJobs(): List<Person> =
    groupBy { it.id }
        .values
        .map { same ->
            val jobs =
                same
                    .flatMap { p ->
                        val job =
                            when (p.type) {
                                org.jellyfin.sdk.model.api.PersonKind.WRITER -> "Guion"
                                org.jellyfin.sdk.model.api.PersonKind.DIRECTOR -> "Dirección"
                                org.jellyfin.sdk.model.api.PersonKind.PRODUCER -> "Producción"
                                org.jellyfin.sdk.model.api.PersonKind.COMPOSER -> "Música"
                                org.jellyfin.sdk.model.api.PersonKind.EDITOR -> "Montaje"
                                org.jellyfin.sdk.model.api.PersonKind.AUTHOR -> "Obra original"
                                else -> p.role
                            }
                        // By job, like "Producción" (Jaime 21-12): "Guion", not "Guionista"
                        job.orEmpty().replace("Guionista", "Guion").split(" · ").filter { it.isNotBlank() }.map { jobOrder(p.type) to it }
                    }.sortedBy { it.first }
                    .distinctBy { it.second }
            (jobs.firstOrNull()?.first ?: 6) to same.first().copy(role = jobs.joinToString(" · ") { it.second })
        }.sortedBy { it.first }
        .map { it.second }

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
    val cast = remember(people) { people.filter { it.type == org.jellyfin.sdk.model.api.PersonKind.ACTOR } }
    val guests = remember(people) { people.filter { it.type == org.jellyfin.sdk.model.api.PersonKind.GUEST_STAR } }
    val crew = remember(people) { people.filter { it !in cast && it !in guests }.withJobs() }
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
