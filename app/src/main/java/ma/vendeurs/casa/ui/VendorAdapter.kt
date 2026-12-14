package ma.vendeurs.casa.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import ma.vendeurs.casa.R
import ma.vendeurs.casa.data.Vendor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    fun distance(meters: Int): String = when {
        meters < 0 -> "distance inconnue"
        meters < 1000 -> "$meters m"
        else -> String.format(Locale.FRANCE, "%.1f km", meters / 1000.0)
    }

    fun date(time: Long): String =
        SimpleDateFormat("dd/MM/yyyy à HH:mm", Locale.FRANCE).format(Date(time))
}

class VendorAdapter(
    private val onOpen: (Vendor) -> Unit,
    private val onCall: (Vendor) -> Unit,
    private val onWhatsapp: (Vendor) -> Unit,
    private val onEmail: (Vendor) -> Unit
) : RecyclerView.Adapter<VendorAdapter.Holder>() {

    private val items = ArrayList<Vendor>()

    fun submit(list: List<Vendor>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.txtName)
        val mine: TextView = view.findViewById(R.id.txtMine)
        val category: TextView = view.findViewById(R.id.txtCategory)
        val address: TextView = view.findViewById(R.id.txtAddress)
        val phone: TextView = view.findViewById(R.id.txtPhone)
        val call: MaterialButton = view.findViewById(R.id.btnCall)
        val whatsapp: MaterialButton = view.findViewById(R.id.btnWhatsapp)
        val email: MaterialButton = view.findViewById(R.id.btnEmail)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_vendor, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val vendor = items[position]
        holder.name.text = vendor.name
        holder.mine.visibility = if (vendor.mine) View.VISIBLE else View.GONE
        holder.category.text = vendor.category + " · " + Format.distance(vendor.distanceMeters)
        holder.address.text = vendor.address.ifBlank { "Adresse non précisée" }
        holder.phone.text = if (vendor.hasPhone) vendor.phone else "Pas de numéro"

        holder.call.isEnabled = vendor.hasPhone
        holder.call.alpha = if (vendor.hasPhone) 1f else 0.4f
        holder.whatsapp.isEnabled = vendor.hasPhone
        holder.whatsapp.alpha = if (vendor.hasPhone) 1f else 0.4f
        holder.email.isEnabled = vendor.hasEmail
        holder.email.alpha = if (vendor.hasEmail) 1f else 0.4f

        holder.itemView.setOnClickListener { onOpen(vendor) }
        holder.call.setOnClickListener { onCall(vendor) }
        holder.whatsapp.setOnClickListener { onWhatsapp(vendor) }
        holder.email.setOnClickListener { onEmail(vendor) }
    }
}
