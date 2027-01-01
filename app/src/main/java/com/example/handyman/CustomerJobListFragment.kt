package com.example.handyman

import android.util.Log
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.EditText
import android.widget.RatingBar
import android.widget.Spinner
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.database.*
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.ktx.storage
import androidx.navigation.fragment.navArgs
import java.time.LocalDateTime
import com.example.handyman.utils.getCurrentYearMonth
import com.example.handyman.utils.incrementMetric
import com.example.handyman.utils.localizedJobStatusLabel

class CustomerJobListFragment : Fragment() {
    private var currentCategoryKey = "allJobs"
    private val args by navArgs<CustomerJobListFragmentArgs>()

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: CustomerJobListAdapter
    private lateinit var customerId: String

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        customerId = args.customerId
        val view = inflater.inflate(R.layout.fragment_customer_job_list, container, false)

        recyclerView = view.findViewById(R.id.recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(context)

        view.findViewById<View>(R.id.btnBack).setOnClickListener {
            val navController = findNavController()
            // After a payment this list is the first screen, so there is nothing to go back to.
            if (navController.previousBackStackEntry != null) {
                navController.popBackStack()
            } else {
                navController.navigate(
                    R.id.serviceCategoryFragment,
                    null,
                    NavOptions.Builder().setPopUpTo(R.id.customerJobListFragment, true).build()
                )
            }
        }

        adapter = CustomerJobListAdapter(
            onViewDetails = { job ->
                // convert your stored String URIs back into Uri[]
                val urisArray: Array<Uri> = job.imageUris
                    .map { Uri.parse(it) }
                    .toTypedArray()

                val action =
                    CustomerJobListFragmentDirections
                        .actionCustomerJobListFragmentToCustomerJobDetailsFragment(
                            customerId   = customerId,
                            jobId        = job.jobId,
                            serviceCategory = job.jobCat,
                            problemDesc  = job.jobDesc,
                            dateFrom     = job.jobDateFrom,
                            dateTo       = job.jobDateTo,
                            timeFrom     = job.jobTimeFrom,
                            timeTo       = job.jobTimeTo,
                            location     = job.jobLocation,
                            salaryFrom   = job.jobSalaryFrom,
                            salaryTo     = job.jobSalaryTo,
                            paymentOption= job.jobPaymentOption,
                            imageUris    = urisArray,
                            assignedTo   = job.assignedTo,
                            jobStatus    = job.jobStatus
                        )
                findNavController().navigate(action)
            },
            onEdit = { job ->
                val customerRef = FirebaseDatabase.getInstance()
                    .getReference("User")
                    .child(customerId)
                    .child("notAssignedJobs")

                // Check if the jobId exists in notAssignedJobs (jobId is stored as a value)
                customerRef.orderByValue().equalTo(job.jobId)
                    .addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(snapshot: DataSnapshot) {
                            if (!snapshot.exists()) {
                                Toast.makeText(
                                    context,
                                    getString(R.string.only_not_yet_assigned_can_be_edited_message),
                                    Toast.LENGTH_SHORT
                                ).show()
                                return
                            }

                            val viewModel: JobPostingViewModel = ViewModelProvider(requireActivity())[JobPostingViewModel::class.java]
                            viewModel.isEditing = true
                            viewModel.jobId = job.jobId
                            viewModel.customerId = customerId
                            viewModel.serviceCategory = job.jobCat
                            viewModel.problemDesc = job.jobDesc
                            viewModel.dateFrom = job.jobDateFrom
                            viewModel.dateTo = job.jobDateTo
                            viewModel.timeFrom = job.jobTimeFrom
                            viewModel.timeTo = job.jobTimeTo
                            viewModel.locationAddress = job.jobLocation
                            viewModel.latitude = job.latitude ?: 0.0
                            viewModel.longitude = job.longitude ?: 0.0
                            viewModel.salaryMin = job.jobSalaryFrom
                            viewModel.salaryMax = job.jobSalaryTo
                            viewModel.paymentOption = job.jobPaymentOption
                            viewModel.imageUris = job.imageUris.map { Uri.parse(it) }

                            val action = CustomerJobListFragmentDirections.actionCustomerJobListFragmentToJobPostingFragment(serviceCategory = job.jobCat)
                            findNavController().navigate(action)
                        }

                        override fun onCancelled(error: DatabaseError) {
                            Toast.makeText(context, getString(R.string.database_error_format, error.message), Toast.LENGTH_SHORT).show()
                        }
                    })
            },
            onDelete = fun(job: Job) {
                val customerRef = FirebaseDatabase.getInstance()
                    .getReference("User")
                    .child(customerId)
                    .child("notAssignedJobs")

                // Check if the job exists in the customer's notAssignedJobs list
                customerRef.orderByValue().equalTo(job.jobId)
                    .addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(customerSnapshot: DataSnapshot) {
                            if (!customerSnapshot.exists()) {
                                Toast.makeText(
                                    context,
                                    getString(R.string.cannot_cancel_message),
                                    Toast.LENGTH_SHORT
                                ).show()
                                return
                            }

                            AlertDialog.Builder(requireContext())
                                .setTitle(R.string.delete_job_title)
                                .setMessage(R.string.delete_job_confirm_message)
                                .setPositiveButton(R.string.yes_btn) { _, _ ->

                                    // Step 1: Set job status to "Inactive"
                                    val jobRef = FirebaseDatabase.getInstance()
                                        .getReference("Job")
                                        .child(job.jobId)

                                    jobRef.child("jobStatus").setValue("Inactive")
                                        .addOnSuccessListener {
                                            Toast.makeText(
                                                context,
                                                getString(R.string.job_marked_inactive_message),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        .addOnFailureListener { e ->
                                            Toast.makeText(
                                                context,
                                                getString(R.string.failed_to_update_job_status_format, e.message),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }

                                    // Step 2: Remove the job ID from notAssignedJobs and allJobs in customer
                                    customerSnapshot.children.forEach { it.ref.removeValue() }
                                    FirebaseDatabase.getInstance()
                                        .getReference("User")
                                        .child(customerId)
                                        .child("allJobs")
                                        .orderByValue().equalTo(job.jobId)
                                        .addListenerForSingleValueEvent(object : ValueEventListener {
                                            override fun onDataChange(allJobsSnapshot: DataSnapshot) {
                                                allJobsSnapshot.children.forEach { it.ref.removeValue() }

                                                // Step 3: Add the job ID to the cancelledJobs list
                                                FirebaseDatabase.getInstance()
                                                    .getReference("User")
                                                    .child(customerId)
                                                    .child("cancelledJobs")
                                                    .push()
                                                    .setValue(job.jobId)
                                            }

                                            override fun onCancelled(error: DatabaseError) {}
                                        })

                                    // Step 4: Update the UI
                                    Toast.makeText(
                                        context,
                                        getString(R.string.job_cancelled_message),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    fetchJobsForCategory(currentCategoryKey)
                                }
                                .setNegativeButton(R.string.no_btn, null)
                                .show()
                        }

                        override fun onCancelled(error: DatabaseError) {
                            Toast.makeText(
                                context,
                                getString(R.string.error_checking_job_existence_format, error.message),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    })
            },
            onUpdate = fun(job: Job) {
                val currentStatus = job.jobStatus

                // build *only* the valid next‐step list
                val nextStatuses = when (currentStatus) {
                    "In-progress" -> arrayOf("Done")
                    "Done"        -> arrayOf()            // nothing left to do
                    else          -> arrayOf("In-progress")  // everything before In-progress
                }

                if (nextStatuses.isEmpty()) {
                    Toast.makeText(context, getString(R.string.no_further_updates_message), Toast.LENGTH_SHORT).show()
                    return
                }

                // now show the dialog with only the valid choices
                val displayStatuses = nextStatuses.map { localizedJobStatusLabel(requireContext(), it) }.toTypedArray()
                var chosen = 0
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.update_status_dialog_title)
                    .setSingleChoiceItems(displayStatuses, 0) { _, which ->
                        chosen = which
                    }
                    .setPositiveButton(R.string.ok_btn) { _, _ ->
                        val newStatus = nextStatuses[chosen]
                        val jobRef = FirebaseDatabase.getInstance()
                            .getReference("Job")
                            .child(job.jobId)

                        jobRef.child("jobStatusCustomer")
                            .setValue(newStatus)
                            .addOnSuccessListener {
                                Toast.makeText(
                                    context,
                                    getString(R.string.status_updated_to_format, localizedJobStatusLabel(requireContext(), newStatus)),
                                    Toast.LENGTH_SHORT
                                ).show()

                                jobRef.child("jobStatusHandyman")
                                    .addListenerForSingleValueEvent(object : ValueEventListener {
                                        override fun onDataChange(snap: DataSnapshot) {
                                            val handymanStatus = snap.getValue(String::class.java)
                                            if (handymanStatus == newStatus) {
                                                jobRef.child("jobStatus")
                                                    .setValue(newStatus)
                                                    .addOnSuccessListener {
                                                        if (newStatus == "Done") {
                                                            //Increment "completedJobs" metric
                                                            val (yearStr, monthStr) = getCurrentYearMonth()
                                                            incrementMetric("serviceAnalytics/2025/$yearStr/$monthStr/jobsCompleted")

                                                            val finishedAt = LocalDateTime.now().toString()
                                                            jobRef.child("finishedBy").setValue(finishedAt)
                                                        }

                                                        if (currentCategoryKey != "allJobs") {
                                                            val updatedList = adapter.currentList.filter { it.jobId != job.jobId }
                                                            adapter.submitList(updatedList)
                                                        }
                                                    }

                                                val (custFrom, hmFrom, toList) = when (newStatus) {
                                                    "In-progress" -> Triple(
                                                        "assignedJobs",    // customer’s old list
                                                        "acceptedJobs",    // handyman’s old list
                                                        "inProgressJobs"   // new list
                                                    )
                                                    "Done" -> Triple(
                                                        "inProgressJobs",
                                                        "inProgressJobs",
                                                        "completedJobs"
                                                    )
                                                    else -> return
                                                }

                                                val custRef = FirebaseDatabase.getInstance()
                                                    .getReference("User")
                                                    .child(customerId)
                                                moveJobId(custRef, custFrom, toList, job.jobId)

                                                val hmRef = FirebaseDatabase.getInstance()
                                                    .getReference("Handyman")
                                                    .child(job.assignedTo)
                                                moveJobId(hmRef, hmFrom, toList, job.jobId)

                                                fetchJobsForCategory(currentCategoryKey)
                                            }
                                        }
                                        override fun onCancelled(e: DatabaseError) {}
                                    })
                            }
                            .addOnFailureListener { e ->
                                Toast.makeText(
                                    context,
                                    getString(R.string.failed_to_update_status_format, e.message),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            },

            onProceedToPayment = { job ->
                if (job.jobStatus != "Done") {
                    Toast.makeText(context, getString(R.string.job_not_marked_done_message), Toast.LENGTH_SHORT).show()
                    return@CustomerJobListAdapter
                }

                val action = CustomerJobListFragmentDirections
                    .actionCustomerJobListFragmentToCustomerJobPaymentFragment(
                        customerId = customerId,
                        jobId = job.jobId
                    )
                findNavController().navigate(action)
            },

            onLeaveReview = { job ->
                showHandymanReviewDialog(job)
            }
        )
        recyclerView.adapter = adapter

        val spinner = view.findViewById<Spinner>(R.id.spinnerStatus)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>, v: View?, pos: Int, id: Long
            ) {
                // Position-based, not string-based: the spinner's displayed text is
                // localized via @array/job_statuses_customer, so comparing it against
                // English literals here would silently break in Bangla. Order must
                // match that array exactly: All, Not assigned, Assigned, In-progress,
                // Done, Cancelled.
                currentCategoryKey = when (pos) {
                    0 -> "allJobs"
                    1 -> "notAssignedJobs"
                    2 -> "assignedJobs"
                    3 -> "inProgressJobs"
                    4 -> "completedJobs"
                    5 -> "cancelledJobs"
                    else -> return
                }
                fetchJobsForCategory(currentCategoryKey)
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }

        return view
    }

    private fun showHandymanReviewDialog(job: Job) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_customer_review, null)
        val ratingBar = dialogView.findViewById<RatingBar>(R.id.ratingBar)
        val etComment = dialogView.findViewById<EditText>(R.id.etComment)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvReviewTitle)
        
        tvTitle.text = getString(R.string.how_was_experience_handyman_message)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.review_handyman_title)
            .setView(dialogView)
            .setPositiveButton(R.string.submit_btn) { _, _ ->
                val rating = ratingBar.rating
                val comment = etComment.text.toString()

                if (rating == 0f) {
                    Toast.makeText(context, getString(R.string.please_provide_rating_message), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val reviewId = reviewIdFor(job.jobId, "customer")
                val review = Review(
                    reviewId = reviewId,
                    jobId = job.jobId,
                    customerId = customerId,
                    handymanId = job.assignedTo,
                    rating = rating,
                    comment = comment,
                    timestamp = java.time.LocalDateTime.now().toString(),
                    reviewerType = "customer"
                )

                FirebaseDatabase.getInstance().getReference("Reviews").child(reviewId)
                    .setValue(review)
                    .addOnSuccessListener {
                        // Mark job as reviewed by customer
                        FirebaseDatabase.getInstance().getReference("Job")
                            .child(job.jobId)
                            .child("isReviewedByCustomer")
                            .setValue(true)
                        
                        Toast.makeText(context, getString(R.string.review_submitted_message), Toast.LENGTH_SHORT).show()
                        fetchJobsForCategory(currentCategoryKey)
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(context, getString(R.string.review_failed_format, e.message), Toast.LENGTH_SHORT).show()
                    }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun moveJobId(
        ref: DatabaseReference,
        fromList: String,
        toList: String,
        jobId: String
    ) {
        ref.child(fromList)
            .orderByValue()
            .equalTo(jobId)
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    snapshot.children.forEach { it.ref.removeValue() }
                    ref.child(toList)
                        .push()
                        .setValue(jobId)
                }
                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun fetchJobsForCategory(category: String) {
        val listRef = FirebaseDatabase.getInstance()
            .getReference("User")
            .child(customerId)
            .child(category)

        Log.d("CustomerJobList", "Fetching jobs for customer: $customerId, category: $category")

        listRef.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(listSnap: DataSnapshot) {
                val jobIds = listSnap.children
                    .mapNotNull { it.getValue(String::class.java) }
                
                Log.d("CustomerJobList", "Found ${jobIds.size} job IDs: $jobIds")
                fetchJobsByIds(jobIds)
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e("CustomerJobList", "Error loading $category: ${error.message}")
                Toast.makeText(context, getString(R.string.error_loading_jobs_message), Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun fetchJobsByIds(jobIds: List<String>) {
        if (jobIds.isEmpty()) {
            adapter.submitList(emptyList())
            return
        }

        FirebaseDatabase.getInstance()
            .getReference("Job")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val jobs = snapshot.children.mapNotNull { jobSnap ->
                        val key = jobSnap.key ?: return@mapNotNull null
                        if (key !in jobIds) return@mapNotNull null
                        val parsed = jobSnap.getValue(Job::class.java) ?: return@mapNotNull null
                        parsed.copy(jobId = key)
                    }
                    Log.d("CustomerJobList", "Fetched ${jobs.size} jobs from Job")
                    adapter.hideStatus = currentCategoryKey == "cancelledJobs"
                    adapter.submitList(jobs)
                }
                override fun onCancelled(error: DatabaseError) {
                    Log.e("CustomerJobList", "Error loading Job data: ${error.message}")
                }
            })
    }
}
