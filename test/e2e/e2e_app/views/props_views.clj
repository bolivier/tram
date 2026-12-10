(ns e2e-app.views.props-views
  (:require [rhizome.core :as rz]))

(defn props-test-page [_locals]
  [:div
   [:button {::rz/on-click {:do           :http/post
                            :http/url     :route/props-save
                            :http/pending :saving?}
             ::rz/props    {:disabled :saving?}}
    "Save"]
   [:p#props-result]])
