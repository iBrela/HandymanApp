package com.example.handyman

import com.google.firebase.auth.FirebaseAuth
import com.example.handyman.utils.readPublicProfile
import com.example.handyman.utils.AccountRole
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.example.handyman.chatbox.ChatClientActivity
import com.example.handyman.utils.SessionManager
import com.google.android.gms.tasks.Tasks
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import org.osmdroid.config.Configuration
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import android.location.Geocoder
import java.util.Locale
import java.util.UUID
import com.example.handyman.utils.localizedServiceCategoryName

class HandymanJobBoardDetailsFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_handyman_job_board_details, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.findViewById<ImageView>(R.id.ivBack).setOnClickListener {
            findNavController().navigateUp()
        }

        val args = HandymanJobBoardDetailsFragmentArgs.fromBundle(requireArguments())

        val customerId = args.customerId
        val jobId = args.jobId
        val serviceName = args.serviceCategory
        val jobDescription = args.problemDesc
        val dateFrom = args.dateFrom
        val dateTo = args.dateTo
        val timeFrom = args.timeFrom
        val timeTo = args.timeTo
        val location = args.location
        val salaryFrom = args.salaryFrom
        val salaryTo = args.salaryTo
        val paymentOption = args.paymentOption
        val assignedTo = args.assignedTo
        val jobStatus = args.jobStatus
        val argLat = args.latitude
        val argLng = args.longitude

        val jobTitle = view.findViewById<TextView>(R.id.tvJobTitle)
        jobTitle.text = if (serviceName.isNotBlank()) localizedServiceCategoryName(requireContext(), serviceName) else getString(R.string.untitled_job_label)
        val salaryDisplay = view.findViewById<TextView>(R.id.tvPrice)
        if (salaryFrom != "" && salaryTo != "") {
            if (paymentOption == "Per Day") {
                salaryDisplay.text = getString(R.string.bdt_range_per_day_format, salaryFrom, salaryTo)
            } else {
                salaryDisplay.text = getString(R.string.bdt_range_format, salaryFrom, salaryTo)
            }
        } else {
            salaryDisplay.text = getString(R.string.to_be_negotiated_message)
        }
        val jobDescDisplay = view.findViewById<TextView>(R.id.tvJobSubtitle)
        jobDescDisplay.text = if (jobDescription.isNotBlank()) jobDescription else ""
        val dateDisplay = view.findViewById<TextView>(R.id.tvDate)
        if (dateFrom == dateTo) {
            dateDisplay.text = dateFrom
        } else {
            dateDisplay.text = getString(R.string.range_dash_format, dateFrom, dateTo)
        }
        val timeDisplay = view.findViewById<TextView>(R.id.tvTime)
        timeDisplay.text = getString(R.string.range_dash_format, timeFrom, timeTo)
        val locationDisplay = view.findViewById<TextView>(R.id.tvAddress)
        
        val customerNameDisplay = view.findViewById<TextView>(R.id.tvTitle)
        val customerRatingDisplay = view.findViewById<TextView>(R.id.tvRating)
        val btnViewProfile = view.findViewById<Button>(R.id.btnViewProfile)
        customerNameDisplay.text = getString(R.string.loading_ellipsis_label)

        // Fetch customer name and rating from Firebase
        readPublicProfile(AccountRole.CUSTOMER, customerId).addOnSuccessListener { profile ->
            if (!isAdded) return@addOnSuccessListener
            val firstName = profile["firstName"] as? String
            val lastName = profile["lastName"] as? String ?: ""
            val rating = (profile["averageRating"] as? Number)?.toDouble() ?: 0.0
            val reviewCount = (profile["reviewCount"] as? Number)?.toInt() ?: 0

            if (firstName != null) {
                customerNameDisplay.text = "$firstName $lastName"
                customerRatingDisplay.text = if (reviewCount > 0) String.format("%.1f", rating) else getString(R.string.no_rating_yet_label)
            } else {
                customerNameDisplay.text = getString(R.string.customer_fallback_name)
                customerRatingDisplay.text = getString(R.string.no_rating_yet_label)
            }
        }

        btnViewProfile.setOnClickListener {
            val intent = Intent(requireContext(), CustomerProfileActivity::class.java).apply {
                putExtra("userId", customerId)
            }
            startActivity(intent)
        }

        val btnMessage: Button = view.findViewById(R.id.btnMessage)

        val btnReturn: Button = view.findViewById(R.id.btnReturn)
        val btnApply: Button = view.findViewById(R.id.btnApply)

        val currentHandymanId = SessionManager.getLoggedInUserId(requireContext())

        btnApply.setOnClickListener {
            btnApply.isEnabled = false
            FirebaseDatabase.getInstance().getReference("Job").child(jobId)
                .child("quotedHandymen").child(currentHandymanId)
                .setValue(true)
                .addOnSuccessListener {
                    if (!isAdded) return@addOnSuccessListener
                    btnApply.text = getString(R.string.applied_label)
                    Toast.makeText(requireContext(), getString(R.string.application_submitted_message), Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener {
                    if (!isAdded) return@addOnFailureListener
                    btnApply.isEnabled = true
                    Toast.makeText(requireContext(), getString(R.string.application_failed_message), Toast.LENGTH_SHORT).show()
                }
        }
        
        // Setup MapView
        val mapView = view.findViewById<MapView>(R.id.mapView)
        mapView.setMultiTouchControls(true)
        
        // Fetch Job to get City/Suburb and Map Coordinates
        val jobRef = FirebaseDatabase.getInstance().getReference("Job").child(jobId)
        jobRef.get().addOnSuccessListener { snapshot ->
            if (!isAdded) return@addOnSuccessListener

            val currentAssignedTo = snapshot.child("assignedTo").getValue(String::class.java)
            // Two formats live under quotedHandymen: new applications are {handymanId: true},
            // legacy quotes (removed quoting feature) are {pushKey: handymanId}. Accept both;
            // getValue(Boolean) would throw on the legacy String values.
            val quotes = snapshot.child("quotedHandymen")
            val alreadyApplied = quotes.child(currentHandymanId).exists() ||
                quotes.children.any { it.value == currentHandymanId }
            if (!currentAssignedTo.isNullOrBlank()) {
                btnApply.isEnabled = false
                btnApply.text = getString(R.string.job_no_longer_available_label)
            } else if (alreadyApplied) {
                btnApply.isEnabled = false
                btnApply.text = getString(R.string.applied_label)
            }

            // Handle Map Coordinates first to use in fallback geocoding
            var lat = (snapshot.child("latitude").value as? Number)?.toDouble()
            var lng = (snapshot.child("longitude").value as? Number)?.toDouble()
            
            // If not in snapshot, fallback to arguments
            if (lat == null || lat == 0.0) lat = argLat.toDouble()
            if (lng == null || lng == 0.0) lng = argLng.toDouble()

            val citySuburb = snapshot.child("citySuburb").getValue(String::class.java)
            if (!citySuburb.isNullOrBlank()) {
                locationDisplay.text = getString(R.string.approximate_location_format, citySuburb)
            } else if (lat != null && lng != null && lat != 0.0 && lng != 0.0) {
                // Fallback Geocoding - Move to background thread to avoid NetworkOnMainThreadException
                val finalLat = lat
                val finalLng = lng
                Thread {
                    try {
                        val geocoder = Geocoder(requireContext(), Locale.getDefault())
                        val addresses = geocoder.getFromLocation(finalLat, finalLng, 1)
                        if (!addresses.isNullOrEmpty()) {
                            val address = addresses[0]
                            val city = address.locality ?: address.subLocality ?: address.subAdminArea ?: address.adminArea
                            activity?.runOnUiThread {
                                locationDisplay.text = if (city != null) getString(R.string.approximate_location_format, city) else getString(R.string.approximate_location_label)
                            }
                        } else {
                            activity?.runOnUiThread {
                                locationDisplay.text = getString(R.string.approximate_location_label)
                            }
                        }
                    } catch (e: Exception) {
                        activity?.runOnUiThread {
                            locationDisplay.text = getString(R.string.approximate_location_label)
                        }
                    }
                }.start()
            } else {
                locationDisplay.text = getString(R.string.approximate_location_label)
            }

            if (lat != null && lng != null && lat != 0.0 && lng != 0.0) {
                mapView.visibility = View.VISIBLE
                val jobLocation = GeoPoint(lat, lng)
                mapView.controller.setZoom(12.0) // Set a reasonable zoom level for the circle
                mapView.controller.setCenter(jobLocation)

                // Add a Circle to show approximate area instead of a pinpoint Marker
                val circle = org.osmdroid.views.overlay.Polygon()
                circle.points = org.osmdroid.views.overlay.Polygon.pointsAsCircle(jobLocation, 5000.0) // 5km radius
                circle.fillPaint.color = Color.argb(50, 0, 0, 255)
                circle.outlinePaint.color = Color.BLUE
                circle.outlinePaint.strokeWidth = 2f
                
                mapView.overlays.add(circle)
                mapView.invalidate()
            } else {
                mapView.visibility = View.GONE
            }
        }

        btnMessage.setOnClickListener {
            val context = requireContext()
            val currentHandymanId = SessionManager.currentUserID ?: return@setOnClickListener
            val compositeChatId = "${jobId}_${currentHandymanId}"

            // Fetch document from Firestore that contains chatroom of job
            val chatRef = FirebaseFirestore.getInstance().collection("chats").document(compositeChatId)
            chatRef.get().addOnSuccessListener { documentSnapshot ->
                if (documentSnapshot.exists()) {
                    // Load memberInfos array from document
                    val memberInfos = documentSnapshot.get("memberInfos") as? List<Map<String, String>> ?: emptyList()

                    // Find the other member (the customer)
                    val otherMember = memberInfos.find { it["uid"] != currentHandymanId }
                    
                    val intent = Intent(context, ChatClientActivity::class.java).apply {
                        putExtra("chatID", compositeChatId)
                        putExtra("uid", otherMember?.get("uid") ?: customerId)
                        putExtra("username", otherMember?.get("username") ?: getString(R.string.customer_fallback_name))
                    }
                    context.startActivity(intent)
                }
                else {
                    // Chat doesn't exist, create it
                    // First fetch customer name
                    readPublicProfile(AccountRole.CUSTOMER, customerId).addOnSuccessListener { profile ->
                        val cName = profile["firstName"] as? String ?: context.getString(R.string.customer_fallback_name)
                        val customerAuthUid = profile["authUid"] as? String
                        val myAuthUid = FirebaseAuth.getInstance().uid
                        if (customerAuthUid == null || myAuthUid == null) {
                            Toast.makeText(context, context.getString(R.string.chat_unavailable_message), Toast.LENGTH_LONG).show()
                            return@addOnSuccessListener
                        }
                        createAndOpenChat(context, compositeChatId, jobId, currentHandymanId, customerId, cName, listOf(customerAuthUid, myAuthUid))
                    }
                }
            }
        }

        // Set a click listener on the return button
        btnReturn.setOnClickListener {
            findNavController().navigateUp()
        }

        displayJobImages(view, jobId)
    }

    private fun createAndOpenChat(context: android.content.Context, chatId: String, jobId: String, handymanId: String, customerId: String, customerName: String, memberAuthUids: List<String>) {
        val hName = SessionManager.getLoggedInUserName(context)
        val newChat = hashMapOf(
            "chatID" to chatId,
            "jobId" to jobId,
            // The security rules only let these logins open the chat.
            "memberAuthUids" to memberAuthUids,
            "memberInfos" to listOf(
                mapOf("uid" to customerId, "username" to customerName),
                mapOf("uid" to handymanId, "username" to hName)
            )
        )
        FirebaseFirestore.getInstance().collection("chats").document(chatId)
            .set(newChat)
            .addOnSuccessListener {
                val intent = Intent(context, ChatClientActivity::class.java).apply {
                    putExtra("chatID", chatId)
                    putExtra("uid", customerId)
                    putExtra("username", customerName)
                }
                context.startActivity(intent)
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, context.getString(R.string.failed_to_create_chat_format, e.message), Toast.LENGTH_SHORT).show()
            }
    }

    private fun displayJobImages(rootView: View, jobId: String) {
        // Get references to your HorizontalScrollView and its LinearLayout container.
        val photoScroll = rootView.findViewById<HorizontalScrollView>(R.id.photoScroll)
        val photosContainer = rootView.findViewById<LinearLayout>(R.id.attachPhotosContainer)

        // Create a reference to the folder "jobImages/<jobId>" in Firebase Storage.
        val storageRef = FirebaseStorage.getInstance().getReference("jobImages").child(jobId)

        // List all files in that folder.
        storageRef.listAll()
            .addOnSuccessListener { listResult ->
                val downloadUrlTasks = mutableListOf<com.google.android.gms.tasks.Task<Uri>>()

                // Add a download URL task for each item found.
                listResult.items.forEach { itemRef ->
                    downloadUrlTasks.add(itemRef.downloadUrl)
                }

                // Wait for all download URL tasks to succeed.
                Tasks.whenAllSuccess<Uri>(downloadUrlTasks)
                    .addOnSuccessListener { uriList ->
                        if (!isAdded) return@addOnSuccessListener
                        
                        // Convert URI list to a list of string URLs.
                        val imageUrls = uriList.map { it.toString() }

                        // Show or hide the scroll view based on whether we have images.
                        photoScroll.visibility = if (imageUrls.isNotEmpty()) View.VISIBLE else View.GONE

                        // Clear any existing views in the container.
                        photosContainer.removeAllViews()

                        // Dynamically create ImageViews and load the images using Glide.
                        for (url in imageUrls) {
                            val context = context ?: break
                            val imageView = ImageView(context)
                            val params = LinearLayout.LayoutParams(400, 400)
                            params.setMargins(8, 8, 8, 8)
                            imageView.layoutParams = params
                            imageView.scaleType = ImageView.ScaleType.CENTER_CROP

                            Glide.with(this)
                                .load(url)
                                .into(imageView)

                            imageView.setOnClickListener {
                                showEnlargedImage(url)
                            }

                            // Add the ImageView to the LinearLayout container.
                            photosContainer.addView(imageView)
                        }
                    }
                    .addOnFailureListener { exception ->
                        // Handle error while getting download URLs.
                        photoScroll.visibility = View.GONE
                    }
            }
            .addOnFailureListener { exception ->
                // Handle error when listing files.
                photoScroll.visibility = View.GONE
            }
    }

    override fun onResume() {
        super.onResume()
        view?.findViewById<MapView>(R.id.mapView)?.onResume()
    }

    override fun onPause() {
        super.onPause()
        view?.findViewById<MapView>(R.id.mapView)?.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        view?.findViewById<MapView>(R.id.mapView)?.onDetach()
    }

    private fun showEnlargedImage(imageUrl: String) {
        val context = context ?: return
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_enlarged_image, null)
        val enlargedImageView = dialogView.findViewById<ImageView>(R.id.ivEnlargedImage)
        val btnClose = dialogView.findViewById<ImageView>(R.id.ivCloseDialog)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.pbLoading)

        progressBar.visibility = View.VISIBLE

        Glide.with(this)
            .load(imageUrl)
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>,
                    isFirstResource: Boolean
                ): Boolean {
                    progressBar.visibility = View.GONE
                    Log.e("GlideError", "Failed to load image: $imageUrl", e)
                    return false
                }

                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable>?,
                    dataSource: DataSource,
                    isFirstResource: Boolean
                ): Boolean {
                    progressBar.visibility = View.GONE
                    return false
                }
            })
            .into(enlargedImageView)

        val dialog = AlertDialog.Builder(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            .setView(dialogView)
            .create()

        btnClose.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }
}
