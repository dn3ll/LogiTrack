package com.example.logitrack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline

sealed class BottomNavItem(val route: String, val icon: @Composable () -> Unit, val label: String) {
    data object Map : BottomNavItem("map", { Icon(Icons.Filled.LocationOn, contentDescription = null) }, "Маршрут")
    data object Parcels : BottomNavItem("parcels", { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null) }, "Посылки")
    data object Scan : BottomNavItem("scan", { Icon(Icons.Default.AddCircle, contentDescription = null) }, "Скан")
}

data class Parcel(
    val id: String,
    val trackCode: String,
    val address: String,
    val status: String,
    val from: GeoPoint,
    val to: GeoPoint
)

data class OsrmGeometry(val coordinates: List<List<Double>>)
data class OsrmRoute(val geometry: OsrmGeometry)
data class OsrmResponse(val routes: List<OsrmRoute>)

class LogiViewModel : ViewModel() {
    var parcels by mutableStateOf(
        listOf(
            Parcel("1", "RU123456789", "г. Москва, ул. Ленина, д. 1", "В пути", GeoPoint(55.7558, 37.6173), GeoPoint(59.9343, 30.3351)),
            Parcel("2", "RU987654321", "г. Москва, ул. Пушкина, д. 10", "Ожидает выдачи", GeoPoint(55.7558, 37.6173), GeoPoint(56.8389, 60.6057)),
            Parcel("3", "RU112233445", "г. Москва, пр. Мира, д. 5", "В пути", GeoPoint(59.9343, 30.3351), GeoPoint(54.7387, 55.9721)),
            Parcel("4", "RU556677889", "г. Москва, ул. Гагарина, д. 22", "Принято", GeoPoint(54.7387, 55.9721), GeoPoint(56.8389, 60.6057))
        )
    )

    var scanResult by mutableStateOf<String?>(null)
    var routePoints by mutableStateOf<List<GeoPoint>>(emptyList())
    var isLoading by mutableStateOf(false)

    fun simulateScan() {
        val pendingParcel = parcels.firstOrNull { it.status == "В пути" || it.status == "Принято" }
        pendingParcel?.let {
            parcels = parcels.map { p ->
                if (p.id == it.id) p.copy(status = "Доставлено") else p
            }
            scanResult = "Обновлено: ${it.trackCode} -> Доставлено"
        } ?: run {
            scanResult = "Нет посылок для сканирования"
        }
    }

    fun updateParcelStatus(id: String) {
        parcels = parcels.map { p ->
            if (p.id == id && p.status != "Доставлено") p.copy(status = "Доставлено") else p
        }
    }

    fun buildRoute(parcel: Parcel) {
        viewModelScope.launch {
            isLoading = true
            try {
                val coords = "${parcel.from.longitude},${parcel.from.latitude};${parcel.to.longitude},${parcel.to.latitude}"
                val url = "http://10.0.2.2:5000/route/v1/driving/$coords?overview=full&geometries=geojson"
                val json = withContext(Dispatchers.IO) { java.net.URL(url).readText() }
                val response = Gson().fromJson(json, OsrmResponse::class.java)
                val points = response.routes.firstOrNull()?.geometry?.coordinates?.map { GeoPoint(it[1], it[0]) } ?: emptyList()
                routePoints = points
            } catch (e: Exception) {
                routePoints = listOf(parcel.from, parcel.to)
            } finally {
                isLoading = false
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", 0))
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainApp()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp(vm: LogiViewModel = viewModel()) {
    val navController = rememberNavController()
    val navItems = listOf(BottomNavItem.Map, BottomNavItem.Parcels, BottomNavItem.Scan)
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("LogiTrack MVP", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary,
                )
            )
        },
        bottomBar = {
            BottomAppBar(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ) {
                navItems.forEach { item ->
                    Spacer(Modifier.weight(1f))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    ) {
                        item.icon()
                        Text(item.label, fontSize = 12.sp, color = if (currentDestination?.hierarchy?.any { it.route == item.route } == true) MaterialTheme.colorScheme.primary else Color.Gray)
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    ) { paddingValues ->
        NavHost(navController, startDestination = BottomNavItem.Map.route, Modifier.padding(paddingValues)) {
            composable(BottomNavItem.Map.route) { MapScreen(vm) }
            composable(BottomNavItem.Parcels.route) { ParcelsScreen(vm) }
            composable(BottomNavItem.Scan.route) { ScanScreen(vm) }
        }
    }
}

@Composable
fun MapScreen(vm: LogiViewModel = viewModel()) {
    val context = LocalContext.current
    val points = vm.routePoints

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                MapView(ctx).apply {
                    setMultiTouchControls(true)
                    controller.setZoom(5.0)
                    controller.setCenter(GeoPoint(55.7558, 37.6173))
                }
            },
            update = { mapView ->
                mapView.overlays.clear()
                if (points.isNotEmpty()) {
                    val polyline = Polyline().apply {
                        setPoints(points)
                        outlinePaint.color = android.graphics.Color.RED
                        outlinePaint.strokeWidth = 10f
                    }
                    mapView.overlays.add(polyline)

                    if (points.size > 1) {
                        val boundingBox = BoundingBox.fromGeoPoints(points)
                        mapView.zoomToBoundingBox(boundingBox, true)
                    }
                }
                mapView.invalidate()
            }
        )

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (vm.isLoading) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(8.dp))
            }

            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Текущий маршрут", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    vm.parcels.filter { it.status == "В пути" }.forEach { parcel ->
                        Text(
                            "${parcel.trackCode}: ${parcel.address}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable { vm.buildRoute(parcel) }.padding(4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ParcelsScreen(vm: LogiViewModel = viewModel()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Список грузов", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
        }
        items(vm.parcels, key = { it.id }) { parcel ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (parcel.status == "Доставлено") Color(0xFFE8F5E9) else Color.White
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(parcel.trackCode, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(parcel.address, fontSize = 14.sp, color = Color.Gray)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(8.dp).background(
                                    color = when (parcel.status) {
                                        "Доставлено" -> Color.Green
                                        "В пути" -> Color.Blue
                                        "Ожидает выдачи" -> Color.Yellow
                                        else -> Color.Gray
                                    },
                                    shape = CircleShape
                                )
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(parcel.status, fontSize = 12.sp, color = Color.DarkGray)
                        }
                    }
                    if (parcel.status != "Доставлено") {
                        FloatingActionButton(
                            onClick = { vm.updateParcelStatus(parcel.id) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Доставлено")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ScanScreen(vm: LogiViewModel = viewModel()) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Помощь логисту", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(32.dp))

        Box(
            modifier = Modifier.size(250.dp).background(Color(0xFF1E1E1E), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (vm.scanResult == null) {
                Text("Наведите камеру на QR-код посылки", color = Color.White, fontSize = 16.sp)
            } else {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.Green, modifier = Modifier.size(80.dp))
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        FloatingActionButton(
            onClick = { vm.simulateScan() },
            modifier = Modifier.size(80.dp)
        ) {
            Icon(Icons.Default.AccountBox, contentDescription = "Сканировать", modifier = Modifier.size(40.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))

        vm.scanResult?.let {
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Text(it, modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
}