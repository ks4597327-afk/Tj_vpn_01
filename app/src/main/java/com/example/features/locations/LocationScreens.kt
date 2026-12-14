package com.example.features.locations

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ServerCatalogueState
import com.example.domain.model.ServerCategory
import com.example.domain.model.ServerNode
import com.example.domain.model.WorldContinent
import com.example.ui.components.EmptyCatalogueCard
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.TjSecondaryButton
import com.example.ui.components.TjSubScreenHeader
import com.example.ui.viewmodel.CountrySummary
import com.example.ui.viewmodel.LocationTab
import com.example.ui.viewmodel.TjVpnMainViewModel
import kotlin.math.ceil

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalWorldMapScreen(
  viewModel: TjVpnMainViewModel,
  onBack: () -> Unit,
  onOpenContinentCountries: (WorldContinent) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val catalogueState by viewModel.catalogueState.collectAsStateWithLifecycle()
  val servers = (catalogueState as? ServerCatalogueState.Ready)?.servers.orEmpty()
  val primary = MaterialTheme.colorScheme.primary
  val outline = MaterialTheme.colorScheme.outline

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_world_map"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 640.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjSubScreenHeader(
        title = "Global Network Map",
        subtitle = "Real server availability by continent",
        onBack = onBack,
      )

      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Canvas(modifier = Modifier.fillMaxWidth().height(190.dp)) {
            val w = size.width
            val h = size.height
            for (i in 1..4) {
              val y = h * (i / 5f)
              drawLine(outline.copy(alpha = 0.45f), Offset(0f, y), Offset(w, y), 1.dp.toPx())
            }
            for (i in 1..5) {
              val x = w * (i / 6f)
              drawLine(outline.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            }

            val americas =
              Path().apply {
                moveTo(w * 0.14f, h * 0.22f)
                lineTo(w * 0.29f, h * 0.18f)
                lineTo(w * 0.31f, h * 0.48f)
                lineTo(w * 0.26f, h * 0.80f)
                lineTo(w * 0.20f, h * 0.56f)
                close()
              }
            val emea =
              Path().apply {
                moveTo(w * 0.44f, h * 0.18f)
                lineTo(w * 0.58f, h * 0.20f)
                lineTo(w * 0.56f, h * 0.72f)
                lineTo(w * 0.45f, h * 0.62f)
                close()
              }
            val apac =
              Path().apply {
                moveTo(w * 0.62f, h * 0.22f)
                lineTo(w * 0.87f, h * 0.28f)
                lineTo(w * 0.84f, h * 0.74f)
                lineTo(w * 0.68f, h * 0.58f)
                close()
              }

            listOf(americas, emea, apac).forEach { continentPath ->
              drawPath(continentPath, color = primary.copy(alpha = 0.14f))
              drawPath(
                continentPath,
                color = primary.copy(alpha = 0.55f),
                style = Stroke(width = 1.5.dp.toPx()),
              )
            }
          }

          Text(
            text =
              if (servers.isEmpty()) {
                "0 operational WireGuard nodes provisioned yet. Real server pins appear once Milestone 4 deploys VPS nodes."
              } else {
                "${servers.size} live HEALTHY WireGuard server(s) verified in Firestore."
              },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Text(
        text = "Browse by Continent",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WorldContinent.entries
          .filter { it != WorldContinent.ALL }
          .forEach { continent ->
            val count =
              servers.count { it.continent.equals(continent.displayName, ignoreCase = true) }
            FilterChip(
              selected = uiState.selectedContinent == continent,
              onClick = { onOpenContinentCountries(continent) },
              label = { Text("${continent.displayName} ($count)") },
              modifier = Modifier.testTag("map_continent_${continent.name.lowercase()}"),
            )
          }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CountrySelectionScreen(
  viewModel: TjVpnMainViewModel,
  onOpenWorldMap: () -> Unit,
  onOpenCityDirectoryTemplate: (String, String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val catalogueState by viewModel.catalogueState.collectAsStateWithLifecycle()
  val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
  val recentIds by viewModel.recentIds.collectAsStateWithLifecycle()

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_country_selection"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 640.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Global Locations",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Organized by continent • Free & Premium tiers",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          IconButton(
            onClick = viewModel::refreshCatalogue,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("locations_refresh_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = "Refresh server catalogue",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = onOpenWorldMap,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("locations_open_map_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Map,
              contentDescription = "Open global world map",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      OutlinedTextField(
        value = uiState.searchQuery,
        onValueChange = viewModel::updateSearchQuery,
        placeholder = { Text("Search country or city...") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("locations_search_input"),
      )

      TabRow(selectedTabIndex = uiState.activeLocationTab.ordinal) {
        LocationTab.entries.forEach { tab ->
          Tab(
            selected = uiState.activeLocationTab == tab,
            onClick = { viewModel.selectLocationTab(tab) },
            text = { Text(tab.label) },
            modifier = Modifier.testTag("locations_tab_${tab.name.lowercase()}"),
          )
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        WorldContinent.entries.forEach { continent ->
          FilterChip(
            selected = uiState.selectedContinent == continent,
            onClick = { viewModel.selectContinent(continent) },
            label = { Text(continent.displayName) },
          )
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ServerCategory.entries.forEach { category ->
          FilterChip(
            selected = uiState.selectedCategory == category,
            onClick = { viewModel.selectCategory(category) },
            label = { Text(category.displayName) },
          )
        }
      }

      when (val state = catalogueState) {
        is ServerCatalogueState.Loading -> {
          Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
        is ServerCatalogueState.Error -> {
          HonestNoticeBanner(
            title = "Catalogue Load Error",
            message = state.message,
            isWarning = true,
          )
        }
        is ServerCatalogueState.BackendUnconfigured -> {
          EmptyCatalogueCard(
            icon = Icons.Rounded.Public,
            title = "No Provisioned Countries Yet",
            description =
              "TJ🪾VPN never shows fake countries, flags, pings, or capacities. Real WireGuard locations populate from Firestore and the backend catalogue API once nodes are deployed.",
            actionLabel = "Inspect City & Server Layout",
            onAction = {
              onOpenCityDirectoryTemplate(uiState.selectedContinent.displayName, "Unprovisioned")
            },
            modifier = Modifier.testTag("locations_empty_card"),
          )
        }
        is ServerCatalogueState.Ready -> {
          val filteredServers =
            remember(
              state.servers,
              favoriteIds,
              recentIds,
              uiState.activeLocationTab,
              uiState.selectedContinent,
              uiState.selectedCategory,
              uiState.searchQuery,
            ) {
              viewModel.filterServers(state.servers, favoriteIds, recentIds)
            }

          val countrySummaries =
            remember(filteredServers, state.countries) {
              val byCountry = filteredServers.groupBy { it.countryName }
              val metaByName = state.countries.associateBy { it.name.lowercase() }
              byCountry
                .map { (countryName, nodes) ->
                  val meta = metaByName[countryName.lowercase()]
                  CountrySummary(
                    countryId = meta?.id ?: nodes.first().countryCode.lowercase(),
                    countryName = countryName,
                    countryCode = meta?.code ?: nodes.first().countryCode,
                    continent = meta?.continent ?: nodes.first().continent,
                    flag = meta?.flag ?: nodes.first().countryCode,
                    serverCount = nodes.size,
                    hasFreeNode = nodes.any { !it.requiresPremium },
                    hasPremiumNode = nodes.any { it.requiresPremium },
                  )
                }
                .sortedBy { it.countryName }
            }

          if (countrySummaries.isEmpty()) {
            EmptyCatalogueCard(
              icon = Icons.Rounded.Public,
              title = "No Provisioned Countries Yet",
              description =
                if (state.servers.isEmpty()) {
                  "TJ🪾VPN is connected to Firestore and verified 0 live HEALTHY WireGuard servers right now. Real locations appear automatically once servers are registered in Milestone 4."
                } else {
                  "No healthy servers match your active continent, tier, or search filters."
                },
              actionLabel = "Inspect City & Server Layout",
              onAction = {
                onOpenCityDirectoryTemplate(uiState.selectedContinent.displayName, "Unprovisioned")
              },
              modifier = Modifier.testTag("locations_empty_card"),
            )
          } else {
            val totalPages = ceil(countrySummaries.size / uiState.pageSize.toDouble()).toInt().coerceAtLeast(1)
            val safePage = uiState.cataloguePage.coerceIn(1, totalPages)
            val pagedCountries =
              countrySummaries.drop((safePage - 1) * uiState.pageSize).take(uiState.pageSize)

            pagedCountries.forEach { summary ->
              Card(
                onClick = { onOpenCityDirectoryTemplate(summary.continent, summary.countryName) },
                modifier =
                  Modifier.fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                    .testTag("country_card_${summary.countryId}"),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              ) {
                Row(
                  modifier = Modifier.padding(16.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = "${summary.flag} ${summary.countryName}",
                      style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                      text = "${summary.continent} • ${summary.serverCount} healthy node(s)",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (summary.hasFreeNode) StatusPill(text = "FREE")
                    if (summary.hasPremiumNode) StatusPill(text = "PREMIUM")
                  }
                }
              }
            }

            if (totalPages > 1) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedButton(
                  onClick = viewModel::previousCataloguePage,
                  enabled = safePage > 1,
                ) {
                  Text("Previous")
                }
                Text("Page $safePage / $totalPages", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(
                  onClick = { viewModel.nextCataloguePage(totalPages) },
                  enabled = safePage < totalPages,
                ) {
                  Text("Next")
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun CityAndServerSelectionScreen(
  continent: String,
  country: String,
  onBack: () -> Unit,
  viewModel: TjVpnMainViewModel? = null,
  modifier: Modifier = Modifier,
) {
  val uiState = viewModel?.uiState?.collectAsStateWithLifecycle()?.value
  val catalogueState = viewModel?.catalogueState?.collectAsStateWithLifecycle()?.value
  val favoriteIds = viewModel?.favoriteIds?.collectAsStateWithLifecycle()?.value ?: emptySet()
  val recentIds = viewModel?.recentIds?.collectAsStateWithLifecycle()?.value ?: emptyList()

  val matchingServers: List<ServerNode> =
    if (viewModel != null && catalogueState is ServerCatalogueState.Ready) {
      viewModel.filterServers(
        servers = catalogueState.servers,
        favoriteServerIds = favoriteIds,
        recentServerIds = recentIds,
        countryFilter = country,
      )
    } else {
      emptyList()
    }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("screen_city_server_selection"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 640.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TjSubScreenHeader(
        title = "Cities & Servers",
        subtitle = "$continent • $country",
        onBack = onBack,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusPill(text = "FREE & PREMIUM TIERS")
        StatusPill(text = "WIREGUARD")
      }

      if (uiState?.actionStatusMessage != null) {
        HonestNoticeBanner(
          title = "Node Selection",
          message = uiState.actionStatusMessage,
          isWarning = false,
        )
      }

      if (matchingServers.isEmpty()) {
        EmptyCatalogueCard(
          icon = Icons.Rounded.Storage,
          title = "Server Slots Awaiting Milestone 4",
          description =
            "Each real server entry displays city, public endpoint, WireGuard protocol, Free/Premium badge, and operational health once live VPS nodes are deployed.",
        )
      } else {
        matchingServers.forEach { server ->
          val isFav = server.serverId in favoriteIds
          val isSelected = uiState?.selectedServer?.serverId == server.serverId
          Card(
            modifier =
              Modifier.fillMaxWidth()
                .border(
                  1.dp,
                  if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                  MaterialTheme.shapes.medium,
                )
                .testTag("server_card_${server.serverId}"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(text = server.city, style = MaterialTheme.typography.titleMedium)
                  Text(
                    text = server.publicEndpoint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(
                  onClick = { viewModel?.toggleFavoriteServer(server.serverId) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(
                    imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (isFav) "Remove favorite" else "Favorite server",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  StatusPill(text = if (server.requiresPremium) "PREMIUM" else "FREE")
                  StatusPill(text = server.healthStatus.name)
                }
                TextButton(
                  onClick = { viewModel?.selectServer(server) },
                  modifier = Modifier.testTag("select_server_${server.serverId}"),
                ) {
                  Text(if (isSelected) "Selected" else "Select Node")
                }
              }
            }
          }
        }
      }
    }
  }
}
