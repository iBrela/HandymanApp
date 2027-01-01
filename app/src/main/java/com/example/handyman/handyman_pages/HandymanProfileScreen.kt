package com.example.handyman.handyman_pages

import com.example.handyman.utils.readPublicProfile
import com.example.handyman.utils.AccountRole
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.rememberAsyncImagePainter
import com.example.handyman.R
import com.example.handyman.Review
import com.example.handyman.utils.SessionManager
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandymanProfileScreen(navController: NavController) {
    val context = LocalContext.current
    
    // Check if handymanId was passed via Intent (for when a customer views it)
    val activity = context as? android.app.Activity
    val intentHandymanId = activity?.intent?.getStringExtra("handymanId")
    
    // Fallback to logged in user ID if no intent ID is present
    val userId = intentHandymanId ?: SessionManager.getLoggedInUserId(context)
    val database = FirebaseDatabase.getInstance().getReference("Handyman")

    var handymanData by remember { mutableStateOf<Map<String, Any>?>(null) }
    var reviews by remember { mutableStateOf<List<Review>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(userId) {
        if (userId != null) {
            fun showProfile(data: Map<String, Any>?) {
                handymanData = data

                // Fetch reviews for this handyman
                val reviewsRef = FirebaseDatabase.getInstance().getReference("Reviews")
                reviewsRef.orderByChild("handymanId").equalTo(userId)
                    .addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(reviewSnapshot: DataSnapshot) {
                            val reviewList = mutableListOf<Review>()
                            for (child in reviewSnapshot.children) {
                                try {
                                    val review = child.getValue(Review::class.java)
                                    if (review != null && review.reviewerType == "customer") {
                                        // Handle legacy rating types (Double/Long) safely
                                        val safeRating = (child.child("rating").value as? Number)?.toFloat() ?: review.rating
                                        reviewList.add(review.copy(rating = safeRating))
                                    }
                                } catch (e: Exception) {
                                    android.util.Log.e("HandymanProfile", "Error parsing review", e)
                                }
                            }
                            reviews = reviewList.sortedByDescending { it.timestamp }
                            isLoading = false
                        }
                        override fun onCancelled(error: DatabaseError) {
                            isLoading = false
                        }
                    })
            }

            if (intentHandymanId != null) {
                // Someone else's profile: only its public fields are readable.
                readPublicProfile(AccountRole.HANDYMAN, userId)
                    .addOnSuccessListener { showProfile(it.ifEmpty { null }) }
                    .addOnFailureListener { isLoading = false }
            } else {
                database.child(userId).addValueEventListener(object : ValueEventListener {
                    @Suppress("UNCHECKED_CAST")
                    override fun onDataChange(snapshot: DataSnapshot) {
                        showProfile(snapshot.value as? Map<String, Any>)
                    }

                    override fun onCancelled(error: DatabaseError) {
                        isLoading = false
                    }
                })
            }
        }
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        val firstName = handymanData?.get("firstName") as? String ?: ""
        val lastName = handymanData?.get("lastName") as? String ?: ""
        val email = handymanData?.get("email") as? String ?: ""
        val trade = handymanData?.get("primaryTrade") as? String ?: stringResource(R.string.no_trade_set_label)
        val bio = handymanData?.get("bio") as? String ?: stringResource(R.string.no_bio_available_label)
        val experience = (handymanData?.get("experienceYears")?.toString()) ?: "0"
        val hourlyRate = (handymanData?.get("hourlyRate")?.toString()) ?: "0"
        val city = handymanData?.get("city") as? String ?: stringResource(R.string.location_not_set_label)
        val photoUrl = handymanData?.get("profileImageUrl") as? String ?: ""
        
        val averageRating = (handymanData?.get("averageRating") as? Number)?.toDouble() ?: 0.0
        val reviewCount = (handymanData?.get("reviewCount") as? Number)?.toInt() ?: 0

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .verticalScroll(rememberScrollState())
        ) {
            // Header with Back Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(Color(0xFF2D2E5E))
            ) {
                IconButton(
                    onClick = {
                        if (!navController.popBackStack()) {
                            activity?.finish()
                        }
                    },
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(8.dp)
                ) {
                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = Color.White)
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 50.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        if (photoUrl.isNotEmpty()) {
                            Image(
                                painter = rememberAsyncImagePainter(photoUrl),
                                contentDescription = stringResource(R.string.cd_profile_picture),
                                modifier = Modifier
                                    .size(100.dp)
                                    .clip(CircleShape)
                                    .border(4.dp, Color.White, CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.sample_handyman),
                                contentDescription = stringResource(R.string.cd_default_profile_picture),
                                modifier = Modifier
                                    .size(100.dp)
                                    .clip(CircleShape)
                                    .border(4.dp, Color.White, CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(60.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("$firstName $lastName", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(trade, fontSize = 16.sp, color = Color.Gray)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(16.dp))
                    Text(city, fontSize = 14.sp, color = Color.Gray)
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Stats Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ProfileStat(label = stringResource(R.string.experience_label), value = stringResource(R.string.years_short_format, experience))
                    ProfileStat(label = stringResource(R.string.rate_label), value = stringResource(R.string.rate_per_hour_format, hourlyRate))
                    ProfileStat(
                        label = if (reviewCount > 0) stringResource(R.string.rating_count_format, reviewCount) else stringResource(R.string.no_rating_label),
                        value = if (reviewCount > 0) String.format("%.1f", averageRating) else "—"
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Bio Section
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.about_me_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(bio, fontSize = 14.sp, color = Color.DarkGray, lineHeight = 20.sp)
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Reviews Section
                if (reviews.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.customer_reviews_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(16.dp))
                        reviews.forEach { review ->
                            HandymanReviewItem(review)
                            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color.LightGray.copy(alpha = 0.5f))
                        }
                    }
                    Spacer(modifier = Modifier.height(32.dp))
                }

                // Edit/KYC Button
                val verificationStatus = handymanData?.get("verificationStatus") as? String ?: "pending"
                
                if (verificationStatus.lowercase() == "approved" && intentHandymanId == null) {
                    Button(
                        onClick = { 
                            navController.navigate("handymanEditProfile")
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2D2E5E)),
                        shape = RoundedCornerShape(25.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.edit_profile_btn))
                    }
                } else if (intentHandymanId == null) {
                    Button(
                        onClick = {
                            navController.navigate("handymanKYCLanding")
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE8A317)),
                        shape = RoundedCornerShape(25.dp)
                    ) {
                        Text(stringResource(R.string.complete_verification_btn))
                    }
                }
                
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun HandymanReviewItem(review: Review) {
    val defaultCustomerName = stringResource(R.string.customer_fallback_name)
    var customerName by remember { mutableStateOf(defaultCustomerName) }
    
    LaunchedEffect(review.customerId) {
        readPublicProfile(AccountRole.CUSTOMER, review.customerId)
            .addOnSuccessListener { profile ->
                val first = profile["firstName"] as? String ?: ""
                val last = profile["lastName"] as? String ?: ""
                if (first.isNotEmpty()) customerName = "$first $last"
            }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(customerName, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFF2D2E5E), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(review.rating.toString(), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (review.comment.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(review.comment, fontSize = 14.sp, color = Color.Gray)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(review.timestamp.split("T").firstOrNull() ?: "", fontSize = 12.sp, color = Color.LightGray)
    }
}

@Composable
fun ProfileStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2D2E5E))
        Text(label, fontSize = 12.sp, color = Color.Gray)
    }
}
