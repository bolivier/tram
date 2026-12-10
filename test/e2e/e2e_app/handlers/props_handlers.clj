(ns e2e-app.handlers.props-handlers
  (:require [tram.core :refer [defroutes]]))

(def ^:private save-delay-ms
  500)

(defn save [_req]
  (Thread/sleep save-delay-ms)
  {:status :ok
   :hiccup [:p#props-result "Saved"]})

(defroutes routes
  [["/props-testing"
    {:name :route/props-test-page
     :get  :view/props-test-page}]
   ["/props-testing/save"
    {:name :route/props-save
     :post {:handler save}}]])
