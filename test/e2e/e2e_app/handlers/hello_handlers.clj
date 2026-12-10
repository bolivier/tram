(ns e2e-app.handlers.hello-handlers
  (:require [tram.core :refer [defroutes]]))

(defroutes routes
  [["/"
    {:name :route/hello
     :get  :view/hello}]])
