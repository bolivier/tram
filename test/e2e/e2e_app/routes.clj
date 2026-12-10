(ns e2e-app.routes
  (:require [e2e-app.handlers.hello-handlers :as hello]
            [e2e-app.handlers.props-handlers :as props]
            [reitit.ring :as ring]))

(def routes
  [""
   ["/js/*" {:get (ring/create-file-handler {:root "target/e2e/js"})}]
   hello/routes
   props/routes])
