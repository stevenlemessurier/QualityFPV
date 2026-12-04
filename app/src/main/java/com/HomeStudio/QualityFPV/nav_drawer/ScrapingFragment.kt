package com.HomeStudio.QualityFPV.nav_drawer

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.view.*
import android.webkit.*
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.HomeStudio.QualityFPV.data.FilterViewModel
import com.HomeStudio.QualityFPV.MainActivity
import com.HomeStudio.QualityFPV.R
import com.HomeStudio.QualityFPV.adapters.RecyclerViewAdapter
import com.HomeStudio.QualityFPV.data.product.Product
import com.HomeStudio.QualityFPV.data.product.ProductViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.*

// Parent fragment that holds logic for scraping webpages for product data
@SuppressLint("SetJavaScriptEnabled")
open class ScrapingFragment: Fragment() {

    private lateinit var mProductViewModel: ProductViewModel
    private lateinit var mFilterViewModel: FilterViewModel
    private val productList: MutableList<Product> = Collections.synchronizedList(mutableListOf())
    private var browser: WebView? = null
    lateinit var prodType: String
    private lateinit var recycView: RecyclerView
    private lateinit var website: String

    // Page currently being loaded/scraped
    private var pageNumber = 1

    // Set when a page's HTML has been handed to showHTML, so repeated onPageFinished calls for one page are ignored
    private var pageHandled = false

    // Incremented every time a new scrape starts, so callbacks from an older scrape (old WebView, old observers) are ignored
    private var scrapeSession = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onDestroyView() {
        scrapeSession++
        browser?.apply {
            stopLoading()
            destroy()
        }
        browser = null
        super.onDestroyView()
    }

    // Used to get Javascript data from websites such as product ratings
    private inner class JSHtmlInterface(
        val productType: String,
        val site: String,
        val session: Int,
        val uiScope: CoroutineScope) {

        // Receives the html of each loaded page. Runs on the WebView's JavaScript thread, which silently
        // swallows exceptions, so every failure is caught here and the scrape is always continued or finished
        // on the main thread. Deciding whether to load the next page only after parsing avoids the race where the
        // next page was requested before the current one had been read.
        @JavascriptInterface
        fun showHTML(html: String) {
            if (session != scrapeSession) return

            val hasNextPage = try {
                val doc = Jsoup.parse(html)
                when (site) {
                    "Pyro Drone" -> parsePyroDrone(doc, productType)
                    "GetFpv" -> parseGetFpv(doc, productType)
                    "RaceDayQuads" -> parseRaceDayQuads(doc, productType)
                    else -> false
                }
            } catch (e: Exception) {
                Log.e("Scraping", "Failed to parse page $pageNumber of $site/$productType", e)
                false
            }

            uiScope.launch {
                if (session != scrapeSession) return@launch
                if (hasNextPage && pageNumber < MAX_PAGES) {
                    pageNumber++
                    loadPage(site, productType)
                } else {
                    finishScrape(site)
                }
            }
        }
    }

    // Parses one page of Pyro Drone products into productList and returns true if there is another page
    private fun parsePyroDrone(doc: Document, productType: String): Boolean {
        for (product in doc.getElementsByClass("grid-view-item")) {
            addProductSafely {
                // Get correct sized image to display
                val highResSrc = product.getElementsByTag("img")[0].attr("src")
                    .replace("200x.jpg", "740x.jpg")
                    .replace("200x.png", "740x.png")

                Product(
                    product.getElementsByClass("grid-view-item__title")[0].text(),
                    productType,
                    "https:".plus(highResSrc),
                    product.getElementsByClass("product-price__price")[0].text(),
                    parseRating(product),
                    "https://pyrodrone.com".plus(product.getElementsByTag("a").attr("href")),
                    "Pyro Drone"
                )
            }
        }
        return doc.getElementsByClass("next").isNotEmpty()
    }

    // Parses one page of GetFpv products into productList and returns true if there is another page
    private fun parseGetFpv(doc: Document, productType: String): Boolean {
        for (i in doc.getElementsByClass("item")) {
            addProductSafely {
                // Get correct size image to display
                val highResSrc = i.getElementsByTag("img").attr("src")
                    .replace("small_image/20x", "image")

                Product(
                    i.getElementsByClass("product-name").text(),
                    productType,
                    highResSrc,
                    (if (i.getElementsByClass("price").size > 1)
                        i.getElementsByClass("price")[1].text()
                    else i.getElementsByClass("price").text()),
                    parseRating(i),
                    i.getElementsByTag("a").attr("href"),
                    "GetFpv"
                )
            }
        }
        return doc.getElementsByClass("next").isNotEmpty()
    }

    // Parses one page of RaceDayQuads products into productList and returns true if there is another page
    private fun parseRaceDayQuads(doc: Document, productType: String): Boolean {
        for (i in doc.getElementsByClass("productgrid--item")) {
            addProductSafely {
                Product(
                    i.getElementsByClass("productitem--title").text(),
                    productType,
                    "https:".plus(i.getElementsByTag("img")[0].attr("src")),
                    (if (i.getElementsByClass("money").size > 1)
                        i.getElementsByClass("money")[1].text()
                    else
                        i.getElementsByClass("money").text()),
                    parseRating(i),
                    "https://racedayquads.com".plus(i.getElementsByTag("a").attr("href")),
                    "RaceDayQuads"
                )
            }
        }
        return doc.getElementsByClass("pagination--next").isNotEmpty()
    }

    // Adds a parsed product, skipping (and logging) any single product whose markup doesn't match
    private inline fun addProductSafely(parse: () -> Product) {
        try {
            productList.add(parse())
        } catch (e: Exception) {
            Log.w("Scraping", "Skipping product that could not be parsed", e)
        }
    }

    // Rating is the yotpo star score multiplied by its number of reviews; 0 if the product has no reviews
    private fun parseRating(item: Element): Double {
        val bottomLine = item.getElementsByClass("yotpo-bottomline")
        if (bottomLine.text().length <= 1) return 0.0
        return try {
            bottomLine.text().substring(0, 3).toDouble() *
                bottomLine[0].getElementsByClass("text-m")[0].text().dropLast(7).toDouble()
        } catch (e: Exception) {
            0.0
        }
    }

    // Extracts the numeric value from a price string such as "$1,299.99"
    private fun parsePrice(price: String): Double? =
        Regex("""\d[\d,]*(\.\d+)?""").find(price)?.value?.replace(",", "")?.toDoubleOrNull()

    // Sorts collected products, saves the top 10 in the price range to the database and hides the progress bar
    private fun finishScrape(site: String) {
        val minPrice = mFilterViewModel.min.value?.toDouble() ?: 0.0
        val maxPrice = mFilterViewModel.max.value?.toDouble() ?: 10000.0

        var products = synchronized(productList) { productList.distinct() }
        Log.d("Scraping", "Collected ${products.size} products from $site over $pageNumber page(s)")

        // RaceDayQuads pages are already sorted by best-selling, the other sites are sorted by rating
        if (site != "RaceDayQuads")
            products = products.sortedByDescending { it.rating }

        val topProducts = products
            .filter { product -> parsePrice(product.price)?.let { it > minPrice && it < maxPrice } ?: false }
            .take(10)

        topProducts.forEach { mProductViewModel.addProduct(it) }

        (activity as? MainActivity)?.toggleProgressBar(false)

        if (topProducts.isEmpty() && context != null) {
            Toast.makeText(requireContext(), "Couldn't find any products on $site", Toast.LENGTH_LONG).show()
        }
    }

    // Loads the current page number of the product type on the selected site
    private fun loadPage(site: String, productType: String) {
        val webView = browser ?: return
        pageHandled = false
        (activity as? MainActivity)?.setProgressText("Loading page $pageNumber...")
        when(site) {
            "Pyro Drone" -> webView.loadUrl("https://pyrodrone.com/collections/$productType?page=$pageNumber")
            "GetFpv" -> webView.loadUrl("https://www.getfpv.com/$productType.html?limit=100&p=$pageNumber")
            "RaceDayQuads" -> webView.loadUrl("https://www.racedayquads.com/collections/$productType?page=$pageNumber&sort_by=best-selling")
        }
    }

    // Clears any previous results and starts scraping from page 1
    private fun startScrape(site: String, productType: String) {
        productList.clear()
        pageNumber = 1
        (activity as? MainActivity)?.toggleProgressBar(true)
        loadPage(site, productType)
    }

    // Manages scraping and recycler view loading of product type passed in
    @SuppressLint("SetJavaScriptEnabled")
    fun getProducts(productType: String, recyclerView: RecyclerView, site: String){

        mFilterViewModel = ViewModelProvider(activity as MainActivity).get(FilterViewModel::class.java)

        // Set background based on site selected
        when(site){
            "Pyro Drone" -> recyclerView.background = resources.getDrawable(R.drawable.background_pyrodrone)
            "GetFpv" -> recyclerView.background = resources.getDrawable(R.drawable.background_getfpv)
            "RaceDayQuads" -> recyclerView.background = resources.getDrawable(R.drawable.background_rdq)
        }

        // Stop any scrape that is still running for a previously selected site
        val session = ++scrapeSession
        browser?.apply {
            stopLoading()
            destroy()
        }
        productList.clear()
        pageNumber = 1

        website = site
        prodType = productType
        recycView = recyclerView
        mProductViewModel = ViewModelProvider(this).get(ProductViewModel::class.java)

        // Setup webview for scraping javascript data
        val webView = WebView(requireContext())
        browser = webView
        webView.apply {
            visibility = View.INVISIBLE
            setLayerType(View.LAYER_TYPE_NONE, null)
            settings.javaScriptEnabled = true
            settings.blockNetworkImage = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.loadsImagesAutomatically = false
            settings.setGeolocationEnabled(false)
            settings.setSupportZoom(false)
        }

        val jInterface = JSHtmlInterface(productType, site, session, viewLifecycleOwner.lifecycleScope)
        webView.addJavascriptInterface(jInterface, "HtmlViewer")

        webView.webViewClient = object: WebViewClient() {

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (session == scrapeSession)
                    (activity as? MainActivity)?.setProgressText("Loading page $pageNumber...")
                super.onPageStarted(view, url, favicon)
            }

            // Hand the page's html to showHTML, which decides whether to load the next page or finish
            override fun onPageFinished(view: WebView?, url: String?) {
                if (session != scrapeSession || pageHandled) return
                pageHandled = true
                view?.evaluateJavascript("javascript:window.HtmlViewer.showHTML('<html>'+document.getElementsByTagName('html')[0].innerHTML+'</html>');",null)
            }
        }

        // Rescrape pages if user selects new range of price
        mFilterViewModel.change.observe(viewLifecycleOwner, {
            if(it && session == scrapeSession) {
                productList.clear()
                mFilterViewModel.setChange(false)
                mProductViewModel.deleteProducts(prodType)
            }
        })

        // Scrape when there are no saved products for this type and site
        mProductViewModel.getProduct(productType, website).observe(viewLifecycleOwner, {
            if (session != scrapeSession) return@observe
            if (it == null)
                startScrape(site, productType)
            else
                (activity as MainActivity).toggleProgressBar(false)
        })


        lateinit var  productRecyclerViewAdapter: RecyclerViewAdapter
        lateinit var productLinearLayoutManager: LinearLayoutManager

        // Setup recycler view based on orientation of device
        when(resources.configuration.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> {
                productRecyclerViewAdapter = RecyclerViewAdapter(false)
                productLinearLayoutManager = LinearLayoutManager(
                    activity,
                    LinearLayoutManager.HORIZONTAL,
                    false
                )
            }
            Configuration.ORIENTATION_PORTRAIT -> {
                productRecyclerViewAdapter = RecyclerViewAdapter(false)
                productLinearLayoutManager = LinearLayoutManager(
                    activity,
                    LinearLayoutManager.VERTICAL,
                    false
                )
            }
        }

        mProductViewModel.readAllProductType(productType, website).observe(
            viewLifecycleOwner,
            { product ->
                productRecyclerViewAdapter.setData(product)
            })

        recyclerView.layoutManager = productLinearLayoutManager
        recyclerView.adapter = productRecyclerViewAdapter
    }

    // Show refresh button in app bar
    override fun onPrepareOptionsMenu(menu: Menu) {
        menu.findItem(R.id.refresh).isVisible = true
        super.onPrepareOptionsMenu(menu)
    }


    // Rescrape for data if refresh button is pressed
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId){
            R.id.refresh -> {
                productList.clear()
                mProductViewModel = ViewModelProvider(this).get(ProductViewModel::class.java)

                mProductViewModel.deleteProducts(prodType)
                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {
        // Safety limit so a site whose "next page" link never disappears can't scrape forever
        private const val MAX_PAGES = 30
    }
}
