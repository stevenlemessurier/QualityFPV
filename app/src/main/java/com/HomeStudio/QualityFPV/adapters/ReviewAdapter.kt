package com.HomeStudio.QualityFPV.adapters

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.HomeStudio.QualityFPV.R
import com.HomeStudio.QualityFPV.data.Review

// The adapter for a recycler view of reviews of a specific product
class ReviewAdapter(private val reviewList: MutableList<Review>) :
    RecyclerView.Adapter<ReviewAdapter.ViewHolder>() {

    private lateinit var context: Context

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        context = parent.context
        return ViewHolder(LayoutInflater
            .from(parent.context)
            .inflate(R.layout.adapter_product_reviews, parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val currentItem = reviewList[position]
        holder.itemView.findViewById<TextView>(R.id.review_title).text = currentItem.reviewTitle
        holder.itemView.findViewById<TextView>(R.id.review_details).text = currentItem.reviewDetails
        holder.itemView.findViewById<TextView>(R.id.review_date).text = currentItem.reviewDate

        // Show number of stars based on review rating
        when (currentItem.reviewScore) {
            4.0 -> holder.itemView.findViewById<View>(R.id.star5).visibility = View.GONE
            3.0 -> {
                holder.itemView.findViewById<View>(R.id.star5).visibility = View.GONE
                holder.itemView.findViewById<View>(R.id.star4).visibility = View.GONE
            }
            2.0 -> {
                holder.itemView.findViewById<View>(R.id.star5).visibility = View.GONE
                holder.itemView.findViewById<View>(R.id.star4).visibility = View.GONE
                holder.itemView.findViewById<View>(R.id.star3).visibility = View.GONE
            }
            1.0 -> {
                holder.itemView.findViewById<View>(R.id.star5).visibility = View.GONE
                holder.itemView.findViewById<View>(R.id.star4).visibility = View.GONE
                holder.itemView.findViewById<View>(R.id.star3).visibility = View.GONE
                holder.itemView.findViewById<View>(R.id.star2).visibility = View.GONE
            }
        }

    }

    override fun getItemCount(): Int {
        return reviewList.size
    }

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)
}